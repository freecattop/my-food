FROM docker.m.daocloud.io/library/ubuntu:22.04

# 避免交互式安装弹窗
ENV DEBIAN_FRONTEND=noninteractive \
    JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 \
    ANDROID_HOME=/opt/android-sdk \
    PATH=$PATH:/opt/gradle-8.7/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/usr/lib/jvm/java-17-openjdk-amd64/bin

# 1. 换国内阿里云 Ubuntu 镜像源，安装基础工具与 OpenJDK 17
RUN sed -i 's@http://.*archive.ubuntu.com@https://mirrors.aliyun.com@g' /etc/apt/sources.list && \
    sed -i 's@http://.*security.ubuntu.com@https://mirrors.aliyun.com@g' /etc/apt/sources.list && \
    apt-get update -qq && \
    apt-get install -y -qq --no-install-recommends \
        openjdk-17-jdk-headless \
        wget \
        unzip \
        curl \
        ca-certificates \
        xz-utils \
        git && \
    rm -rf /var/lib/apt/lists/*

# 2. 从 npmmirror 国内镜像下载安装 Node.js 20.10.0 (极速免国外源)
RUN wget -nv https://npmmirror.com/mirrors/node/v20.10.0/node-v20.10.0-linux-x64.tar.xz -O /tmp/node.tar.xz && \
    tar -xJf /tmp/node.tar.xz -C /usr/local --strip-components=1 && \
    rm -f /tmp/node.tar.xz && \
    npm config set registry https://registry.npmmirror.com

# 3. 安装 Android SDK 35 (仅下载本项目必须组件，体积精简)
RUN mkdir -p /opt/android-sdk/cmdline-tools && \
    wget -nv https://dl.google.com/android/repository/commandlinetools-linux-9477386_latest.zip -O /tmp/tools.zip && \
    unzip -oq /tmp/tools.zip -d /opt/android-sdk/cmdline-tools && \
    mv /opt/android-sdk/cmdline-tools/cmdline-tools /opt/android-sdk/cmdline-tools/latest && \
    yes | /opt/android-sdk/cmdline-tools/latest/bin/sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0" && \
    rm -f /tmp/tools.zip

# 4. 安装 Gradle 8.7 (使用腾讯云高速镜像)
RUN wget -nv https://mirrors.cloud.tencent.com/gradle/gradle-8.7-bin.zip -O /tmp/gradle.zip && \
    unzip -oq /tmp/gradle.zip -d /opt/ && \
    chmod +x /opt/gradle-8.7/bin/gradle && \
    rm -f /tmp/gradle.zip

# 5. 预置 Maven 阿里云国内镜像源，后续执行 gradle 命令无需重复配置
RUN mkdir -p /root/.gradle && \
    echo "settingsEvaluated { settings ->" > /root/.gradle/init.gradle && \
    echo "  settings.pluginManagement {" >> /root/.gradle/init.gradle && \
    echo "    repositories {" >> /root/.gradle/init.gradle && \
    echo "      maven { url 'https://maven.aliyun.com/repository/gradle-plugin' }" >> /root/.gradle/init.gradle && \
    echo "      maven { url 'https://maven.aliyun.com/repository/public' }" >> /root/.gradle/init.gradle && \
    echo "      maven { url 'https://maven.aliyun.com/repository/google' }" >> /root/.gradle/init.gradle && \
    echo "    }" >> /root/.gradle/init.gradle && \
    echo "  }" >> /root/.gradle/init.gradle && \
    echo "  settings.dependencyResolutionManagement {" >> /root/.gradle/init.gradle && \
    echo "    repositories {" >> /root/.gradle/init.gradle && \
    echo "      maven { url 'https://maven.aliyun.com/repository/google' }" >> /root/.gradle/init.gradle && \
    echo "      maven { url 'https://maven.aliyun.com/repository/public' }" >> /root/.gradle/init.gradle && \
    echo "    }" >> /root/.gradle/init.gradle && \
    echo "  }" >> /root/.gradle/init.gradle && \
    echo "}" >> /root/.gradle/init.gradle

WORKDIR /workspace
