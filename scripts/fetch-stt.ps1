# Run from PowerShell before building a fresh checkout: .\scripts\fetch-stt.ps1
# Requires Windows curl.exe. No credentials, model server or runtime downloads.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$models = Join-Path $root 'assets\seda'
$libs = Join-Path $root 'app\libs'
New-Item -ItemType Directory -Path $models, $libs -Force | Out-Null

function Get-VerifiedSttFile {
    param([string]$Uri, [string]$File, [string]$Sha256)

    if ((Test-Path -LiteralPath $File -PathType Leaf) -and
        (Get-FileHash -Algorithm SHA256 -LiteralPath $File).Hash -eq $Sha256) {
        Write-Host "Verified $(Split-Path -Leaf $File)"
        return
    }
    $part = "$File.$([Guid]::NewGuid().ToString('N')).part"
    try {
        Write-Host "Downloading $(Split-Path -Leaf $File)"
        curl.exe --fail --silent --show-error --location --proto '=https' --proto-redir '=https' --connect-timeout 20 --max-time 600 --retry 3 --output $part $Uri
        if ($LASTEXITCODE -ne 0) { throw "Download failed for $Uri" }
        if ((Get-FileHash -Algorithm SHA256 -LiteralPath $part).Hash -ne $Sha256) {
            throw "Unexpected SHA-256 for $Uri"
        }
        Move-Item -LiteralPath $part -Destination $File -Force
    } finally {
        if (Test-Path -LiteralPath $part) { Remove-Item -LiteralPath $part -Force }
    }
}

$moon = Join-Path $root 'assets\moonshine'
New-Item -ItemType Directory -Path $moon -Force | Out-Null
Get-VerifiedSttFile 'https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx' "$moon\silero.onnx" '9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6'
Get-VerifiedSttFile 'https://raw.githubusercontent.com/snakers4/silero-vad/446da2ad95fc90d67a3b12e12ea3f5410b9b3ec4/LICENSE' "$moon\LICENSE-silero.txt" '2e63e9a38b6e8fc0c7bc37ce174caca1862870856c6daf5697cfb785e925520b'
$ref = '44c6a90c5d5e7923c6f646bad20f6fa98f90ec99'
$uri = "https://huggingface.co/ozankaraali/qitv-asr-tr-moonshine-mid/resolve/$ref"
Get-VerifiedSttFile "$uri/onnx/encoder_model_quantized.onnx" "$moon\encoder.onnx" 'b02b632759363d2856c29f401b030816f38131a4c7b802ff4f702cae6185ac3b'
Get-VerifiedSttFile "$uri/onnx/decoder_model_merged_quantized.onnx" "$moon\decoder.onnx" '786ac576707d6a7cc19f241a839b29033b3d29215306b9f4fdab99bd9a8dee8c'
Get-VerifiedSttFile "$uri/onnx/tokens.txt" "$moon\tokens.txt" '8766e1592373d47ea3f7e52975840a96c51f8d0b4b8619c7bdb951f650eb21ba'
Get-VerifiedSttFile "$uri/NOTICE" "$moon\MIT.txt" '61d4de8536973e048d69f2064677c3c0a78073213ace14d0d2764731448aed26'
@"
QiTV ASR Turkish Moonshine Medium by Ozan Karaali (ozankaraali)
https://huggingface.co/ozankaraali/qitv-asr-tr-moonshine-mid/tree/$ref
Unmodified INT8 ONNX weights and tokens. The ONNX files were renamed.
Creative Commons Attribution 4.0 International
https://creativecommons.org/licenses/by/4.0/
Based on Moonshine Streaming by Useful Sensors (see MIT.txt).
Voice activity detection: Silero VAD, Silero Team, MIT (LICENSE-silero.txt)
https://github.com/snakers4/silero-vad
"@ | Set-Content -LiteralPath "$moon\NOTICE.txt" -Encoding UTF8

$revision = '032365c4fbe10411e3ae367b5f2e8eabb0711a82'
$source = "https://huggingface.co/atasoglu/seda-v0.2/resolve/$revision"
Get-VerifiedSttFile "$source/c32/encoder.int8.onnx" "$models\encoder.int8.onnx" '54ef613bee3469cf7ab44284c08461d78c0f9cbdba4498fc77bf96d625aa07d3'
Get-VerifiedSttFile "$source/c32/decoder.onnx" "$models\decoder.onnx" 'd108635fa0d598ddfc62dfdbb052ce88b7a6622f1d03e09b02554a26d6872e91'
Get-VerifiedSttFile "$source/c32/joiner.int8.onnx" "$models\joiner.int8.onnx" 'ed933990d058f3d1b8e2263459e87d4153e6eb74b8d4a55f26074065e67a6717'
Get-VerifiedSttFile "$source/tokens.txt" "$models\tokens.txt" 'f6e134fa357558d0c4ab56fbe380323c30e3d50a13fe402a68328d5a13c2236b'
Get-VerifiedSttFile 'https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar' "$libs\sherpa-onnx-2.0.4.aar" '1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc'
Get-VerifiedSttFile 'https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v2.0.4/LICENSE' "$models\LICENSE-sherpa-onnx.txt" 'cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30'
Get-VerifiedSttFile 'https://raw.githubusercontent.com/microsoft/onnxruntime/v1.22.0/LICENSE' "$models\LICENSE-onnxruntime.txt" '2f07c72751aed99790b8a4869cf2311df85a860b22ded05fa22803587a48922c'

@"
seda-v0.2 by atasoglu (Turkish speech recognition, unchanged c32 model and tokens)
https://huggingface.co/atasoglu/seda-v0.2/tree/$revision
Creative Commons Attribution-ShareAlike 4.0 International
https://creativecommons.org/licenses/by-sa/4.0/
Training data credits and licenses:
https://huggingface.co/atasoglu/seda-v0.2/blob/$revision/README.md#license

sherpa-onnx 2.0.4 by the sherpa-onnx contributors
https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4
Apache License 2.0 (LICENSE-sherpa-onnx.txt)

ONNX Runtime by Microsoft Corporation
https://github.com/microsoft/onnxruntime
MIT License (LICENSE-onnxruntime.txt)
"@ | Set-Content -LiteralPath "$models\NOTICE.txt" -Encoding UTF8
