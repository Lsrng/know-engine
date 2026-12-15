package cn.gzhu.know.document.service;

import java.util.Locale;

final class ContentPrecheck {

	static final int SAMPLE_LIMIT = 8192;

	private static final int MAX_CONTROL_CHAR_PERCENT = 10;

	private static final byte[] PDF_HEADER = "%PDF-".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

	private static final byte[] OLE2_HEADER = { (byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
			(byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1 };

	private static final byte[] ZIP_HEADER = { 0x50, 0x4B, 0x03, 0x04 };

	private static final byte[][] KNOWN_BINARY_HEADERS = {
			PDF_HEADER,
			OLE2_HEADER,
			ZIP_HEADER,
			{ 0x50, 0x4B, 0x05, 0x06 },
			{ (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A },
			{ (byte) 0xFF, (byte) 0xD8, (byte) 0xFF },
			"GIF87a".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
			"GIF89a".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
			{ 'I', 'I', 0x2A, 0x00 },
			{ 'M', 'M', 0x00, 0x2A },
			{ (byte) 0x1F, (byte) 0x8B },
			{ 0x37, 0x7A, (byte) 0xBC, (byte) 0xAF, 0x27, 0x1C },
			{ 'R', 'a', 'r', '!', 0x1A, 0x07 },
			{ 0x7F, 'E', 'L', 'F' }
	};

	private ContentPrecheck() {
	}

	static boolean matchesExtension(String extension, byte[] sample) {
		return switch (extension.toLowerCase(Locale.ROOT)) {
			case "pdf" -> startsWith(sample, PDF_HEADER);
			case "doc", "xls" -> startsWith(sample, OLE2_HEADER);
			case "docx", "xlsx" -> startsWith(sample, ZIP_HEADER);
			case "txt", "md" -> isPlainText(sample);
			default -> false;
		};
	}

	private static boolean startsWith(byte[] sample, byte[] header) {
		if (sample.length < header.length) {
			return false;
		}
		for (int i = 0; i < header.length; i++) {
			if (sample[i] != header[i]) {
				return false;
			}
		}
		return true;
	}

	private static boolean isPlainText(byte[] sample) {
		for (byte[] header : KNOWN_BINARY_HEADERS) {
			if (startsWith(sample, header)) {
				return false;
			}
		}
		if (isWebp(sample)) {
			return false;
		}
		int controlCount = 0;
		for (byte b : sample) {
			int value = b & 0xFF;
			if (value == 0) {
				return false;
			}
			if ((value < 0x20 && value != '\t' && value != '\n' && value != '\r' && value != '\f')
					|| value == 0x7F) {
				controlCount++;
			}
		}
		return controlCount * 100 <= sample.length * MAX_CONTROL_CHAR_PERCENT;
	}

	private static boolean isWebp(byte[] sample) {
		return sample.length >= 12
				&& sample[0] == 'R' && sample[1] == 'I' && sample[2] == 'F' && sample[3] == 'F'
				&& sample[8] == 'W' && sample[9] == 'E' && sample[10] == 'B' && sample[11] == 'P';
	}
}
