# Creates a local synthetic Turkish fixture for the Android test APK only.
# Uses the Windows Turkish voice, does not play sound or access the microphone.
$ErrorActionPreference = 'Stop'
$dir = Join-Path $PSScriptRoot '..\app\build\speech-test'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$tmp = Join-Path $dir 'phrase.wav'
$voice = New-Object -ComObject SAPI.SpVoice
$turkish = New-Object -ComObject SAPI.SpObjectToken
$turkish.SetId('HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Speech_OneCore\Voices\Tokens\MSTTS_V110_trTR_Tolga')
$voice.Voice = $turkish
$wave = New-Object -ComObject SAPI.SpFileStream
$wave.Format.Type = 18
$wave.Open($tmp, 3, $false)
try {
    $voice.AudioOutputStream = $wave
    $voice.Speak('Bugün yeni bir pasta tarifi deniyorum. Önce yumurta ve şekeri karıştırıyorum. Sonra biraz süt ve un ekliyorum.', 0) | Out-Null
} finally { $wave.Close() }
$data = [IO.File]::ReadAllBytes($tmp)
if ([BitConverter]::ToInt32($data,24) -ne 16000 -or [BitConverter]::ToInt16($data,22) -ne 1 -or [BitConverter]::ToInt16($data,34) -ne 16) { throw 'Expected 16 kHz mono PCM16' }
for ($p = 12; $p + 8 -le $data.Length; $p += 8 + $size + ($size % 2)) {
    $size = [BitConverter]::ToInt32($data, $p + 4)
    if ([Text.Encoding]::ASCII.GetString($data,$p,4) -eq 'data') {
        [IO.File]::WriteAllBytes((Join-Path $dir 'phrase.pcm'),$data[($p+8)..($p+7+$size)])
        Remove-Item -LiteralPath $tmp
        return
    }
}
throw 'Missing PCM data'
