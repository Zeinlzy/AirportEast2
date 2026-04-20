# AirportEast2 服务器部署说明

本文档对应当前仓库的部署方式:

- 基础设施使用 Docker Compose 运行
- 业务应用使用 `java -jar` 运行
- 数据通过 Docker volume 和宿主机目录持久化

## 1. 当前项目依赖

当前项目由以下部分组成:

- Spring Boot 应用, 默认端口 `8888`
- PostgreSQL + pgvector, 默认映射端口 `15434`
- 本地 MySQL 服务, 默认端口 `3306`
- Ollama, 默认映射端口 `11434`
- ASR HTTP, 默认映射端口 `9001`
- ASR WebSocket, 默认映射端口 `9002`
- TTS, 默认映射端口 `9102`

## 2. 必须持久化的数据

部署时至少保留下面这些数据:

### Docker volume

由 `docker-compose.yml` 创建并持久化:

- `airporteast2_postgres_data`
- `airporteast2_ollama_data`
- `airporteast2_asr_cache`

说明:

- PostgreSQL 知识库数据保存在 `airporteast2_postgres_data`
- MySQL 业务数据保存在宿主机本地 MySQL 中
- Ollama 模型和缓存保存在 `airporteast2_ollama_data`
- Whisper 模型缓存保存在 `airporteast2_asr_cache`

### 宿主机目录

需要跟随项目目录一起保留:

- `data/docs`
- `models/piper`

说明:

- `data/docs` 是当前知识库文档目录, 默认配置来自 `RAG_DOCS_PATH=data/docs`
- `models/piper` 是 TTS 模型挂载目录, 容器以只读方式读取

## 3. 推荐目录结构

建议服务器上统一放在 `/opt/airporteast2`:

```text
/opt/airporteast2
├── docker-compose.yml
├── .env
├── deploy/
├── data/docs/
├── models/piper/
├── target/AirportEast2-0.0.1-SNAPSHOT.jar
└── app.env                      # jar 运行环境变量
```

如果你使用 CI 打包, 也可以只上传:

- `docker-compose.yml`
- `.env`
- `deploy/sql`
- `models/piper`
- `data/docs`
- `target/AirportEast2-0.0.1-SNAPSHOT.jar`

## 4. 服务器准备

建议环境:

- Linux x86_64
- Docker Engine + Docker Compose Plugin
- JDK 17
- 至少 8GB 内存

如果 Ollama、ASR、TTS 都部署在同一台机器, 实际建议内存更高。

## 5. 配置文件准备

### 基础设施配置

复制根目录 `.env` 并修改敏感信息:

- `POSTGRES_PASSWORD`
- `DATA_MODULE_DB_PASSWORD`
- `JWT_SECRET`

不要直接使用仓库里的默认密码上线。

### jar 配置

应用运行环境建议单独使用 `deploy/app.env.example` 作为模板生成 `/opt/airporteast2/app.env`。
其中 `/opt/airporteast2/app.env` 里的 `KB_DB_PASSWORD`、`DATA_MODULE_DB_USERNAME`、`DATA_MODULE_DB_PASSWORD`
必须与 `.env` / `docker compose` 实际创建出的数据库账号密码保持一致，否则接口会在运行时出现数据库认证失败。

## 6. 启动顺序

### 第一步: 构建 jar

在项目根目录执行:

```bash
./mvnw -DskipTests clean package
```

产物默认是:

```text
target/AirportEast2-0.0.1-SNAPSHOT.jar
```

### 第二步: 启动基础设施

在项目根目录执行:

```bash
docker compose up -d postgres ollama vocotype-http vocotype-ws piper-tts
```

查看状态:

```bash
docker compose ps
```

### 第三步: 预拉取 Ollama 模型

应用默认会用到两个模型:

- `qwen2.5:3b`
- `mxbai-embed-large`

首次部署请执行:

```bash
docker compose exec ollama ollama pull qwen2.5:3b
docker compose exec ollama ollama pull mxbai-embed-large
```

### 第四步: 启动 jar

这一节分两种场景:

#### 场景 A: 在当前机器先做本机验证

如果你还没有上 Linux 服务器, 而是在当前仓库目录先验证, 不要使用 `/opt/airporteast2/...` 路径。

先在项目根目录生成本地 `app.env`:

```bash
cp deploy/app.env.example app.env
```

然后执行:

```bash
set -a
source ./app.env
set +a
java -jar ./target/AirportEast2-0.0.1-SNAPSHOT.jar
```

#### 场景 B: 在 Linux 服务器正式启动

只有当你已经把项目部署到 Linux 服务器, 并且目录类似下面这样时, 才使用 `/opt/airporteast2/...` 路径:

```text
/opt/airporteast2
```

先生成服务器上的 `app.env`:

```bash
cp /opt/airporteast2/deploy/app.env.example /opt/airporteast2/app.env
```

然后执行:

```bash
set -a
source /opt/airporteast2/app.env
set +a
java -jar /opt/airporteast2/target/AirportEast2-0.0.1-SNAPSHOT.jar
```

确认无误后再配置 `systemd`。

## 7. systemd 部署

仓库已提供模板:

- `deploy/airporteast2.service`

推荐做法:

1. 复制到 `/etc/systemd/system/airporteast2.service`
2. 按服务器实际路径修改 `WorkingDirectory`、`EnvironmentFile`、`ExecStart`
3. 执行以下命令:

```bash
sudo systemctl daemon-reload
sudo systemctl enable airporteast2
sudo systemctl start airporteast2
sudo systemctl status airporteast2
```

查看日志:

```bash
journalctl -u airporteast2 -f
```

## 8. 连接关系

当前推荐连接方式如下:

- jar 运行在宿主机
- jar 通过宿主机映射端口访问 Docker 中的基础设施

因此应用环境变量建议保持:

- `KB_DB_URL=jdbc:postgresql://127.0.0.1:15434/airport_east`
- `DATA_MODULE_DB_URL=jdbc:mysql://127.0.0.1:3306/airporteast2?...`
- `OLLAMA_BASE_URL=http://127.0.0.1:11434`
- `ASR_SERVICE_URL=http://127.0.0.1:9001`
- `ASR_STREAM_URL=ws://127.0.0.1:9002/asr/ws`
- `TTS_SERVICE_URL=http://127.0.0.1:9102`

这和当前仓库默认配置保持一致, 迁移成本最低。

## 9. 验证清单

上线后建议依次验证:

1. `docker compose ps` 中基础设施全部为 `Up` 或 `healthy`
2. `curl http://127.0.0.1:11434/api/tags` 能返回 Ollama 模型列表
3. `curl http://127.0.0.1:9001/health` 返回 ASR 健康状态
4. `curl http://127.0.0.1:9102/health` 返回 TTS 健康状态
5. `systemctl status airporteast2` 显示 `active (running)`
6. 浏览器打开 `http://<server-ip>:8888/swagger-ui/index.html`

## 10. 备份建议

至少备份下面几部分:

- PostgreSQL volume
- MySQL volume
- `data/docs`
- `models/piper`
- `/opt/airporteast2/app.env`
- 根目录 `.env`

如果只是重建容器, Docker volume 不会丢失; 但如果删除 volume, 数据会丢。

## 11. 常见问题

### 1) 为什么 jar 不放进 Docker?

你当前想要的部署方式是:

- 基础设施容器化
- 业务应用独立发布

这在排查 Java 进程问题、替换 jar、查看日志时都更直接, 对当前项目是合适的。

### 2) 数据到底存在哪?

- 结构化数据: Docker volume
- 知识库原始文档: `data/docs`
- TTS 模型文件: `models/piper`

### 3) 重新发布 jar 会不会丢数据?

不会, 只要你没有删除 Docker volume, 并且 `data/docs` / `models/piper` 仍然保留。
