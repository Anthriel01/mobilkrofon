# Creates synthetic Turkish and English fixtures for the Android test APK only.
# Uses Windows voices, does not play sound or access the microphone.
$ErrorActionPreference = 'Stop'
$dir = Join-Path $PSScriptRoot '..\app\build\speech-test'
New-Item -ItemType Directory -Force -Path $dir | Out-Null
function New-SpeechFixture([string]$name, [string]$token, [string]$sentence) {
    $tmp = Join-Path $dir "$name.wav"
    $voice = New-Object -ComObject SAPI.SpVoice
    $speaker = New-Object -ComObject SAPI.SpObjectToken
    $speaker.SetId($token)
    $voice.Voice = $speaker
    $wave = New-Object -ComObject SAPI.SpFileStream
    $wave.Format.Type = 18
    $wave.Open($tmp, 3, $false)
    try {
        $voice.AudioOutputStream = $wave
        $voice.Speak($sentence, 0) | Out-Null
    } finally { $wave.Close() }
    $data = [IO.File]::ReadAllBytes($tmp)
    if ([BitConverter]::ToInt32($data,24) -ne 16000 -or [BitConverter]::ToInt16($data,22) -ne 1 -or [BitConverter]::ToInt16($data,34) -ne 16) { throw 'Expected 16 kHz mono PCM16' }
    for ($p = 12; $p + 8 -le $data.Length; $p += 8 + $size + ($size % 2)) {
        $size = [BitConverter]::ToInt32($data, $p + 4)
        if ([Text.Encoding]::ASCII.GetString($data,$p,4) -eq 'data') {
            [IO.File]::WriteAllBytes((Join-Path $dir "$name.pcm"),$data[($p+8)..($p+7+$size)])
            Remove-Item -LiteralPath $tmp
            return
        }
    }
    throw 'Missing PCM data'
}
New-SpeechFixture 'phrase' 'HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Speech_OneCore\Voices\Tokens\MSTTS_V110_trTR_Tolga' 'Bugün yeni bir pasta tarifi deniyorum. Önce yumurta ve şekeri karıştırıyorum. Sonra biraz süt ve un ekliyorum.'
New-SpeechFixture 'english' 'HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Speech\Voices\Tokens\TTS_MS_EN-US_ZIRA_11.0' 'Please send me the shopping list tomorrow morning. I need some milk and sugar for the cake.'
