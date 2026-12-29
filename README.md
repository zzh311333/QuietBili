# 静搜 · QuietBili

一个轻量的 Android B 站搜索工具。打开时只有海边壁纸和搜索框，不加载视频流。灵感来自 [SimpleBili](https://github.com/IppClub/SimpleBili)。

![桌面图标预览](B3-preview.png)

## 安装与使用

从 [v1.3 发布页](https://github.com/zzh311333/QuietBili/releases/tag/v1.3) 下载 QuietBili-1.3.apk，支持 Android 8.0 及以上版本。

- 输入关键词后按搜索键，在应用内打开 B 站搜索结果。
- 点击 ☆ 登录 B 站，选择自己创建的收藏夹，按页查看视频。可在收藏夹列表底部退出登录。
- 横竖屏和系统深色模式分别使用不同的壁纸。

首页与收藏列表由应用绘制。登录、搜索结果和播放使用 B 站网页，网页内容和可用性由 B 站决定。收藏夹请求将网页登录凭据发送给 B 站接口。本项目与哔哩哔哩官方无关联。

当前版本已验证 APK 签名，尚未完成安卓真机测试。

## 本地构建

在 Windows 下准备 PowerShell 7.4+、JDK 21、Python 3 和 Android SDK（Platform 35、Build Tools 35.0.0）。设置 JAVA_HOME 和 ANDROID_HOME，将 Python 加入 PATH。在仓库根目录执行以下命令。

```powershell
./build.ps1
```

第一次构建会在 build 目录生成本机签名密钥和密码文件。请妥善备份，勿提交。自行签名的安装包不能直接覆盖使用不同密钥签名的版本。

图标资源已包含在仓库中。需要重新生成图标时，将 Inkscape 的 bin 目录加入 PATH，再运行 `python artwork/render.py`。
