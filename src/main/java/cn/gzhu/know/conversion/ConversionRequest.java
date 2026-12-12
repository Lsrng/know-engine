package cn.gzhu.know.conversion;

public record ConversionRequest(long documentId, String originalFilename, String extension, byte[] content) {
}
