package cn.gzhu.know.chunk.splitter;

import java.util.ArrayList;
import java.util.List;

import cn.gzhu.know.chunk.model.ChunkDraft;
import cn.gzhu.know.chunk.model.ChunkLevel;
import cn.gzhu.know.chunk.model.ChunkType;

import org.springframework.stereotype.Component;

@Component
public class MarkdownChunkSplitter implements ChunkSplitter {

	static final int HARD_LIMIT = 1000;

	static final int LEAF_TARGET = 500;

	static final int OVERLAP = 100;

	static final int MIN_TAIL = 100;

	private static final String PREAMBLE_PATH = "(前言)";

	@Override
	public List<ChunkDraft> split(String markdown) {
		List<ChunkDraft> drafts = new ArrayList<>();
		for (Section section : sections(markdown == null ? "" : markdown)) {
			List<Unit> units = units(section.lines());
			if (units.isEmpty()) {
				continue;
			}
			List<Unit> bounded = new ArrayList<>();
			for (Unit unit : units) {
				if (length(unit.text()) > HARD_LIMIT) {
					bounded.addAll(explode(unit));
				}
				else {
					bounded.add(unit);
				}
			}
			String content = join(bounded.stream().map(Unit::text).toList());
			if (length(content) <= HARD_LIMIT) {
				ChunkType type = bounded.size() == 1 ? bounded.get(0).type() : ChunkType.TEXT;
				drafts.add(new ChunkDraft(ChunkLevel.LEAF, type, section.path(), content, null));
				continue;
			}
			int parent = drafts.size();
			drafts.add(new ChunkDraft(ChunkLevel.SECTION, ChunkType.TEXT, section.path(), content, null));
			for (Piece piece : pack(bounded)) {
				drafts.add(new ChunkDraft(ChunkLevel.LEAF, piece.type(), section.path(), piece.text(), parent));
			}
		}
		return drafts;
	}

	private List<Section> sections(String markdown) {
		String[] lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
		List<Section> sections = new ArrayList<>();
		List<Heading> stack = new ArrayList<>();
		List<String> buffer = new ArrayList<>();
		String path = PREAMBLE_PATH;
		boolean inFence = false;
		for (String line : lines) {
			String trimmed = line.trim();
			if (isFence(trimmed)) {
				inFence = !inFence;
				buffer.add(line);
				continue;
			}
			if (!inFence && isHeading(trimmed)) {
				flush(sections, path, buffer);
				int level = headingLevel(trimmed);
				while (!stack.isEmpty() && stack.get(stack.size() - 1).level() >= level) {
					stack.remove(stack.size() - 1);
				}
				stack.add(new Heading(level, trimmed.substring(level).trim()));
				path = pathOf(stack);
				continue;
			}
			buffer.add(line);
		}
		flush(sections, path, buffer);
		return sections;
	}

	private void flush(List<Section> sections, String path, List<String> buffer) {
		List<String> lines = new ArrayList<>(buffer);
		buffer.clear();
		while (!lines.isEmpty() && lines.get(0).isBlank()) {
			lines.remove(0);
		}
		while (!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) {
			lines.remove(lines.size() - 1);
		}
		if (lines.isEmpty()) {
			return;
		}
		sections.add(new Section(path, lines));
	}

	private String pathOf(List<Heading> stack) {
		StringBuilder path = new StringBuilder();
		for (Heading heading : stack) {
			if (path.length() > 0) {
				path.append(" > ");
			}
			path.append(heading.title());
		}
		return path.toString();
	}

	private List<Unit> units(List<String> lines) {
		List<Unit> units = new ArrayList<>();
		int i = 0;
		while (i < lines.size()) {
			String trimmed = lines.get(i).trim();
			if (trimmed.isEmpty()) {
				i++;
				continue;
			}
			if (isFence(trimmed)) {
				int end = i + 1;
				while (end < lines.size() && !isFence(lines.get(end).trim())) {
					end++;
				}
				end = Math.min(end + 1, lines.size());
				units.add(new Unit(ChunkType.CODE, joinLines(lines.subList(i, end))));
				i = end;
				continue;
			}
			if (isHtmlTableStart(trimmed)) {
				int end = i + 1;
				while (end < lines.size() && !lines.get(end).toLowerCase().contains("</table>")) {
					end++;
				}
				end = Math.min(end + 1, lines.size());
				units.add(new Unit(ChunkType.TABLE, joinLines(lines.subList(i, end))));
				i = end;
				continue;
			}
			if (isTableStart(lines, i)) {
				int end = i + 2;
				while (end < lines.size() && isTableRow(lines.get(end))) {
					end++;
				}
				units.add(new Unit(ChunkType.TABLE, joinLines(lines.subList(i, end))));
				i = end;
				continue;
			}
			int end = i;
			while (end < lines.size() && !lines.get(end).trim().isEmpty() && !isFence(lines.get(end).trim())
					&& !isHtmlTableStart(lines.get(end).trim()) && !isTableStart(lines, end)) {
				end++;
			}
			units.add(new Unit(ChunkType.TEXT, joinLines(lines.subList(i, end))));
			i = end;
		}
		return units;
	}

	private List<Unit> explode(Unit unit) {
		return switch (unit.type()) {
			case TABLE -> explodeTable(unit.text());
			case CODE -> explodeLines(unit.text(), ChunkType.CODE);
			default -> explodeText(unit.text());
		};
	}

	private List<Unit> explodeTable(String text) {
		List<String> lines = List.of(text.split("\n", -1));
		List<String> header = new ArrayList<>(lines.subList(0, Math.min(2, lines.size())));
		List<Unit> parts = new ArrayList<>();
		List<String> current = new ArrayList<>(header);
		for (int i = header.size(); i < lines.size(); i++) {
			current.add(lines.get(i));
			if (length(joinLines(current)) > HARD_LIMIT && current.size() > header.size() + 1) {
				current.remove(current.size() - 1);
				parts.add(new Unit(ChunkType.TABLE, joinLines(current)));
				current = new ArrayList<>(header);
				current.add(lines.get(i));
			}
		}
		if (current.size() > header.size()) {
			parts.add(new Unit(ChunkType.TABLE, joinLines(current)));
		}
		return parts.isEmpty() ? List.of(new Unit(ChunkType.TABLE, text)) : parts;
	}

	private List<Unit> explodeLines(String text, ChunkType type) {
		List<String> lines = List.of(text.split("\n", -1));
		List<Unit> parts = new ArrayList<>();
		List<String> current = new ArrayList<>();
		for (String line : lines) {
			current.add(line);
			if (length(joinLines(current)) > HARD_LIMIT && current.size() > 1) {
				current.remove(current.size() - 1);
				parts.add(new Unit(type, joinLines(current)));
				current = new ArrayList<>();
				current.add(line);
			}
		}
		if (!current.isEmpty()) {
			parts.add(new Unit(type, joinLines(current)));
		}
		return parts.isEmpty() ? List.of(new Unit(type, text)) : parts;
	}

	private List<Unit> explodeText(String text) {
		List<Unit> parts = new ArrayList<>();
		int total = length(text);
		int start = 0;
		while (total - start > HARD_LIMIT) {
			int end = start + HARD_LIMIT;
			int cut = -1;
			for (int i = end; i > start; i--) {
				if (isTerminator(codePointAt(text, i))) {
					cut = i + 1;
					break;
				}
			}
			if (cut <= start) {
				cut = end;
			}
			parts.add(new Unit(ChunkType.TEXT, slice(text, start, cut)));
			start = cut;
		}
		parts.add(new Unit(ChunkType.TEXT, slice(text, start, total)));
		return parts;
	}

	private List<Piece> pack(List<Unit> units) {
		List<Piece> pieces = new ArrayList<>();
		StringBuilder buffer = new StringBuilder();
		ChunkType bufferType = ChunkType.TEXT;
		int bufferUnits = 0;
		for (Unit unit : units) {
			if (buffer.length() == 0) {
				buffer.append(unit.text());
				bufferType = unit.type();
				bufferUnits = 1;
				continue;
			}
			String candidate = buffer + "\n\n" + unit.text();
			if (length(candidate) <= LEAF_TARGET) {
				buffer.setLength(0);
				buffer.append(candidate);
				bufferUnits++;
				bufferType = ChunkType.TEXT;
				continue;
			}
			pieces.add(new Piece(buffer.toString(), bufferUnits == 1 ? bufferType : ChunkType.TEXT));
			String tail = unit.type() == ChunkType.TEXT ? overlapTail(buffer.toString()) : "";
			String joined = tail.isEmpty() ? unit.text() : tail + "\n\n" + unit.text();
			if (length(joined) > HARD_LIMIT) {
				joined = unit.text();
				bufferType = unit.type();
				bufferUnits = 1;
			}
			else {
				bufferUnits = tail.isEmpty() ? 1 : 2;
				bufferType = tail.isEmpty() ? unit.type() : ChunkType.TEXT;
			}
			buffer.setLength(0);
			buffer.append(joined);
		}
		if (buffer.length() > 0) {
			pieces.add(new Piece(buffer.toString(), bufferUnits == 1 ? bufferType : ChunkType.TEXT));
		}
		mergeTinyTail(pieces);
		return pieces;
	}

	private void mergeTinyTail(List<Piece> pieces) {
		if (pieces.size() < 2) {
			return;
		}
		Piece last = pieces.get(pieces.size() - 1);
		if (length(last.text()) >= MIN_TAIL) {
			return;
		}
		Piece previous = pieces.get(pieces.size() - 2);
		String merged = previous.text() + "\n\n" + last.text();
		if (length(merged) > HARD_LIMIT) {
			return;
		}
		pieces.set(pieces.size() - 2, new Piece(merged, previous.type()));
		pieces.remove(pieces.size() - 1);
	}

	private String overlapTail(String text) {
		int total = length(text);
		if (total <= OVERLAP) {
			return "";
		}
		int start = total - OVERLAP;
		for (int i = start; i < total; i++) {
			if (isTerminator(codePointAt(text, i))) {
				String candidate = slice(text, i + 1, total).stripLeading();
				return candidate.isEmpty() ? slice(text, start, total) : candidate;
			}
		}
		return slice(text, start, total);
	}

	private boolean isHeading(String trimmed) {
		int level = headingLevel(trimmed);
		return level >= 1 && level <= 6 && trimmed.length() > level && Character.isWhitespace(trimmed.charAt(level));
	}

	private int headingLevel(String trimmed) {
		int level = 0;
		while (level < trimmed.length() && trimmed.charAt(level) == '#') {
			level++;
		}
		return level;
	}

	private boolean isFence(String trimmed) {
		return trimmed.startsWith("```") || trimmed.startsWith("~~~");
	}

	private boolean isHtmlTableStart(String trimmed) {
		return trimmed.toLowerCase().startsWith("<table");
	}

	private boolean isTableRow(String line) {
		return line.trim().startsWith("|");
	}

	private boolean isTableStart(List<String> lines, int index) {
		return isTableRow(lines.get(index)) && index + 1 < lines.size() && isTableSeparator(lines.get(index + 1));
	}

	private boolean isTableSeparator(String line) {
		String trimmed = line.trim();
		return trimmed.startsWith("|") && trimmed.contains("-") && trimmed.replaceAll("[\\s|:\\-]", "").isEmpty();
	}

	private boolean isTerminator(int codePoint) {
		return codePoint == '。' || codePoint == '！' || codePoint == '？' || codePoint == '；' || codePoint == '.'
				|| codePoint == '!' || codePoint == '?' || codePoint == ';';
	}

	private int length(String text) {
		return text.codePointCount(0, text.length());
	}

	private int codePointAt(String text, int index) {
		return text.codePointAt(text.offsetByCodePoints(0, index));
	}

	private String slice(String text, int from, int to) {
		return text.substring(text.offsetByCodePoints(0, from), text.offsetByCodePoints(0, to));
	}

	private String join(List<String> texts) {
		return String.join("\n\n", texts);
	}

	private String joinLines(List<String> lines) {
		return String.join("\n", lines);
	}

	private record Heading(int level, String title) {
	}

	private record Section(String path, List<String> lines) {
	}

	private record Unit(ChunkType type, String text) {
	}

	private record Piece(String text, ChunkType type) {
	}
}
