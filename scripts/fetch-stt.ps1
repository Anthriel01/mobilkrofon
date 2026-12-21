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
