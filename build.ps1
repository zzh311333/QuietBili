$ErrorActionPreference="Stop"
$PSNativeCommandUseErrorActionPreference=$true
Set-Location $PSScriptRoot
$jdk=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin'}elseif(Test-Path 'build/jdk.path'){Get-Content 'build/jdk.path' -First 1}else{Split-Path (Get-Command javac.exe).Source}
$bt="build\android-15"
$jar="build\sdk\android-35\android.jar"
if($env:ANDROID_HOME){
    $bt=Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
    $jar=Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'
}
python media.py
$libs=Get-Content build/media/jars.txt
$work="build/run-"+[Guid]::NewGuid().ToString("N")
New-Item -ItemType Directory -Force "$work/generated","$work/classes","$work/dex" | Out-Null
& "$bt\aapt2.exe" compile --dir res -o "$work/res.zip"
& "$bt\aapt2.exe" compile --dir build/media/core/res -o "$work/core.zip"
& "$bt\aapt2.exe" compile --dir build/media/media3-exoplayer/res -o "$work/exo.zip"
& "$bt\aapt2.exe" link -A assets -I $jar --manifest AndroidManifest.xml --java "$work/generated" --extra-packages 'androidx.core:androidx.media3.exoplayer' -o build/base.apk "$work/res.zip" "$work/core.zip" "$work/exo.zip"
$generated=Get-ChildItem "$work/generated" -Recurse -Filter R.java | ForEach-Object FullName
& "$jdk\javac.exe" -encoding UTF-8 --release 8 -classpath "$jar;$($libs -join ';')" -d "$work/classes" Main.java ActionSheet.java JingliDialog.java CommentPanel.java LocalRecords.java OfflineVideo.java SeekPreview.java LibraryData.java Wallpaper.java BiliApi.java SearchPage.java PlayerPage.java DanmakuView.java AudioService.java Updater.java Library.java Covers.java VideoGrid.java PlaybackPolicy.java Listening.java ListenClock.java EpisodeSheet.java $generated
python -c "import zipfile,pathlib; p=pathlib.Path('$work/classes'); z=zipfile.ZipFile('$work/classes.jar','w'); [z.write(f,f.relative_to(p)) for f in p.rglob('*.class')]; z.close()"
& "$jdk\java.exe" -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $jar --output "$work/dex" "$work/classes.jar" $libs
python -c "import zipfile,pathlib; z=zipfile.ZipFile('build/base.apk','a'); [z.write(f,f.name) for f in pathlib.Path('$work/dex').glob('classes*.dex')]; z.close()"
& "$bt\zipalign.exe" -f 4 build/base.apk build/aligned.apk
if (!(Test-Path build/sign.jks)){
 [guid]::NewGuid().ToString() | Set-Content build/sign.pass
 & "$jdk\keytool.exe" -genkeypair -alias local -keystore build/sign.jks -storepass:file build/sign.pass -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=QuietBili Local"
}
& "$jdk\java.exe" -jar "$bt/lib/apksigner.jar" sign --ks build/sign.jks --ks-pass file:build/sign.pass --out JingLi-2.8.4.apk build/aligned.apk
& "$jdk\java.exe" -jar "$bt/lib/apksigner.jar" verify --verbose JingLi-2.8.4.apk
& "$bt\aapt2.exe" dump badging JingLi-2.8.4.apk | Select-Object -First 12
