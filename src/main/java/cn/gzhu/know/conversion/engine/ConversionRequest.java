package cn.gzhu.know.conversion.engine;

public record ConversionRequest(long documentId, String originalFilename, String extension, byte[] content) {
}
