package cn.gzhu.know.conversion.engine;

/**
 * 转换产物中的附属文件，例如 Markdown 图片锚点指向的图片。
 *
 * @param name 相对转换产物目录的路径，例如 {@code images/xxx.jpg}
 */
public record ConversionAsset(String name, byte[] bytes) {
}
