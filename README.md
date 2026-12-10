# know-engine

基于 Spring Boot 的后端项目。当前处于骨架阶段：已有一个可启动的 Spring Boot 应用和基础测试，业务逻辑将逐步补充。

## 技术栈

| 项目 | 版本 |
| --- | --- |
| Java | 21 |
| Spring Boot | 4.2.0 |
| 构建工具 | Maven |
| groupId / artifactId | `cn.gzhu` / `know` |

## 目录结构

```text
know-engine/
├── pom.xml
├── .gitignore
└── src/
    ├── main/
    │   ├── java/cn/gzhu/know/KnowApplication.java
    │   └── resources/application.yaml   # 本地配置，不提交
    └── test/
        └── java/cn/gzhu/know/KnowApplicationTests.java
```

## 本地运行

环境要求：JDK 21、Maven 3.x。

```bash
mvn spring-boot:run
```

打包后运行：

```bash
mvn package
java -jar target/know-0.0.1-SNAPSHOT.jar
```

## 配置说明

`src/main/resources/application.yaml` 已在 `.gitignore` 中，不会提交到仓库。首次拉取代码后请在本地自行创建，最小内容如下：

```yaml
spring:
  application:
    name: know
```

后续接入数据库账号、API Key 等敏感配置时，同样只放在本地文件（或使用环境变量），不要写入仓库。

## 版本管理约定

`.gitignore` 已排除本地配置、skill 文件、构建产物和 IDE 文件。如果某个文件曾经提交过，只写进 `.gitignore` 不会取消跟踪，需要先执行 `git rm --cached <文件>`。
