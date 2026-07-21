# 局域网文件共享

Spring Boot 4.0.6 + Java 21 + 原生 HTML/CSS/JavaScript。

## 功能

- 递归浏览配置根目录中的任意层级目录
- 下载单个文件，支持 HTTP Range 断点续传
- 下载单个文件夹，服务端实时 ZIP，不生成临时压缩包
- 选择多个文件或文件夹，打包为一个 ZIP 下载
- 向当前目录上传一个或多个文件
- 8MB 分块上传，网络中断后重新选择同一文件可继续上传
- 单文件下载支持 HTTP Range；文件夹和批量下载采用实时 ZIP 流式输出
- 防止 `../`、绝对路径、符号链接等方式越过共享根目录
- 自动清理过期上传临时文件

## 配置共享目录

编辑 `src/main/resources/application.yml`：

```yaml
file-share:
  root: D:/share
```

Linux/麒麟示例：

```yaml
file-share:
  root: /data/share
```

也可以在启动时覆盖：

```bash
java -jar lan-file-share-1.0.0.jar --file-share.root=D:/share
```

## 打包运行

```bash
mvn clean package -DskipTests
java -jar target/lan-file-share-1.0.0.jar
```

本机访问：`http://localhost:8080`

局域网其它电脑访问：`http://服务器局域网IP:8080`

Windows 防火墙需要允许 TCP 8080 入站；麒麟/Linux 需要开放对应防火墙端口。

## 注意

当前版本没有登录鉴权。同一局域网内能访问 8080 端口的电脑，都可以浏览、下载和覆盖上传文件。

同名上传会在完整文件上传成功后原子替换旧文件。文件夹/批量 ZIP 是实时生成的流，不支持从 ZIP 中间位置续传；单文件下载和文件上传支持断点续传。
