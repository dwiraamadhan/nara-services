# Windows counterpart of scripts/fetch-model.sh (no Git Bash needed).
# Downloads the Tier-1 IndoBERT ONNX model (gitignored, ~120 MB, above GitHub's 100 MB file limit)
# from a GitHub Release into models\nara-intent-onnx\ and verifies it against the committed checksum.
# Works on Windows PowerShell 5.1 and PowerShell 7+.
#
# Usage (from the repo root):
#   powershell -ExecutionPolicy Bypass -File scripts\fetch-model.ps1
#   $env:NARA_MODEL_TAG = "nlu-model-v3"; powershell -ExecutionPolicy Bypass -File scripts\fetch-model.ps1
$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"   # the PS 5.1 progress bar makes Invoke-WebRequest very slow

$Repo = if ($env:NARA_MODEL_REPO) { $env:NARA_MODEL_REPO } else { "dwiraamadhan/nara-services" }
$Tag = if ($env:NARA_MODEL_TAG) { $env:NARA_MODEL_TAG } else { "nlu-model-v3" }
$Asset = "model.quant.onnx"

$Root = Split-Path -Parent $PSScriptRoot
$Dir = Join-Path $Root "models\nara-intent-onnx"
$Target = Join-Path $Dir $Asset
$SumFile = Join-Path $Dir "model.sha256"

function Get-Sha256([string]$Path) {
    (Get-FileHash -Algorithm SHA256 -LiteralPath $Path).Hash.ToLowerInvariant()
}

if (-not (Test-Path -LiteralPath $SumFile)) {
    Write-Host "Missing $SumFile (expected checksum). Pull the latest repo first." -ForegroundColor Red
    exit 1
}
$Expected = ((Get-Content -LiteralPath $SumFile -TotalCount 1) -split '\s+')[0].ToLowerInvariant()

if ((Test-Path -LiteralPath $Target) -and ((Get-Sha256 $Target) -eq $Expected)) {
    Write-Host "Model already present and verified: $Target"
    exit 0
}

$Tmp = Join-Path $Dir (".download." + [Guid]::NewGuid().ToString("N"))
try {
    Write-Host "Downloading $Asset from $Repo release $Tag ..."
    $UseGh = $false
    if (Get-Command gh -ErrorAction SilentlyContinue) {
        & gh auth status *> $null
        $UseGh = ($LASTEXITCODE -eq 0)
    }
    if ($UseGh) {
        & gh release download $Tag -R $Repo -p $Asset -O $Tmp --clobber
        if ($LASTEXITCODE -ne 0) { throw "gh release download failed (exit $LASTEXITCODE)" }
    } else {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $Url = "https://github.com/$Repo/releases/download/$Tag/$Asset"
        $Attempt = 0
        while ($true) {
            $Attempt++
            try {
                Invoke-WebRequest -Uri $Url -OutFile $Tmp -UseBasicParsing
                break
            } catch {
                if ($Attempt -ge 3) { throw "Download failed from $Url : $($_.Exception.Message)" }
                Write-Host "Download attempt $Attempt failed, retrying ..."
                Start-Sleep -Seconds 2
            }
        }
    }

    $Actual = Get-Sha256 $Tmp
    if ($Actual -ne $Expected) {
        throw "Checksum mismatch: expected $Expected, got $Actual"
    }

    Move-Item -LiteralPath $Tmp -Destination $Target -Force
    Write-Host "Model verified and installed at $Target"
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
} finally {
    if (Test-Path -LiteralPath $Tmp) { Remove-Item -LiteralPath $Tmp -Force }
}
