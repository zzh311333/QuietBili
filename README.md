# 静哩 · QuietBili

静哩是一款适用于 **Android 8.0 及以上**的第三方 B 站客户端，支持手机横屏和竖屏。

## 为什么做静哩

有时打开 B 站只是为了找一条视频，却容易被首页推荐分散注意力。静哩的首页只有壁纸、小电视和搜索框，打开应用就可以直接找想看的内容。点 ☆ 可登录 B 站并打开自己的收藏夹。

## 下载与使用

- 从 [GitHub Releases](https://github.com/zzh311333/QuietBili/releases/latest) 下载 APK，在安卓手机上安装。
- 在首页搜索关键词，也可以粘贴 B 站视频链接或 BV 号。点首页小电视可检查更新。
- 静哩由个人独立开发，与哔哩哔哩官方无关联。

## 隐私

开发者不会收集使用者的任何信息。静哩没有自建数据服务器，也没有接入广告、统计和追踪服务。搜索、登录与播放会直接访问 B 站，检查更新会访问 GitHub。登录状态、观看进度、搜索记录、离线缓存和自选壁纸保存在本机。

## 从源码构建

在 Windows 上准备 PowerShell 7.4+、JDK 21、Python 3 和 Android SDK（Platform 35、Build Tools 35.0.0），设置 `JAVA_HOME` 和 `ANDROID_HOME` 后运行 `./build.ps1`。首次构建需要联网下载依赖。自行签名的 APK 需使用相同签名才能覆盖安装。第三方许可见 [third-party.txt](assets/third-party.txt)。
