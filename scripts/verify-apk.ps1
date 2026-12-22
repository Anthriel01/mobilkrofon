param([string]$Apk = "$PSScriptRoot\..\app\build\outputs\apk\debug\app-debug.apk")
$ErrorActionPreference = 'Stop'
$apkPath = (Resolve-Path -LiteralPath $Apk).Path
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bin = Get-ChildItem -LiteralPath "$sdk\build-tools" -Directory |
    Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' -and [version]$_.Name -ge [version]'35.0.0' } |
    Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
if (!$bin) { throw 'Install Android build-tools 35 or newer' }
& (Join-Path $bin.FullName 'apksigner.bat') verify $apkPath
if ($LASTEXITCODE -ne 0) {throw 'Signature verification failed'}
& (Join-Path $bin.FullName 'zipalign.exe') -c -P 16 4 $apkPath
if ($LASTEXITCODE -ne 0) {throw 'APK alignment check failed'}
$info = & (Join-Path $bin.FullName 'aapt.exe') dump badging $apkPath
if ($LASTEXITCODE -ne 0) { throw 'Failed to read APK manifest' }
if ($info -match "android.permission.INTERNET") {throw 'Unexpected Internet permission'}
if (!($info -match "launchable-activity: name='app.mobilkrofon.MainActivity'")) {throw 'Missing launcher'}
$info | Select-String -Pattern 'package: name|application: label|launchable-activity|native-code:'

Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($apkPath)
try {
    foreach($file in @('seda/encoder.int8.onnx','seda/decoder.onnx','seda/joiner.int8.onnx','seda/tokens.txt',
        'moonshine/encoder.onnx','moonshine/decoder.onnx','moonshine/tokens.txt','moonshine/silero.onnx',
        'moonshine/NOTICE.txt','moonshine/MIT.txt','moonshine/LICENSE-silero.txt')) {
        $entry=$zip.GetEntry("assets/$file")
        if (!$entry -or !$entry.Length) {throw "Missing $file"}
        $sha=[Security.Cryptography.SHA256]::Create()
        $stream=$entry.Open()
        try {
            $hash=[BitConverter]::ToString($sha.ComputeHash($stream)).Replace('-','')
            if ($hash -ne (Get-FileHash -LiteralPath "$PSScriptRoot\..\assets\$file").Hash) {throw "Model mismatch $file"}
        } finally { $stream.Dispose(); $sha.Dispose() }
    }
    foreach($lib in @('libonnxruntime.so','libsherpa-onnx-jni.so','libmp3lame.so','libmobilkrofon_mp3.so')) {
        if (!$zip.GetEntry("lib/arm64-v8a/$lib")) {throw "Missing $lib"}
    }
    if (!($zip.Entries | Where-Object {$_.FullName -like 'res/*/studio.jpg'})) {throw 'Missing microphone image'}
    if (!($zip.Entries | Where-Object {$_.FullName -like 'res/*/broadcast.png'})) {throw 'Missing full-screen microphone'}
} finally { $zip.Dispose() }
Write-Output 'Verified offline APK, signature, alignment, launcher, artwork, model and native libraries.'
