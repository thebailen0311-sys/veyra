# Speaks every line with Marlow and renders the trailer. The key is only kept while this runs.
Set-Location (Join-Path $PSScriptRoot '..\..')
if (-not $env:FISH_API_KEY) {
    $k = Read-Host 'Fish Audio key' -AsSecureString
    $env:FISH_API_KEY = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($k)).Trim()
}
if (-not $env:VEYRA_SONG) { $env:VEYRA_SONG = Join-Path $env:USERPROFILE 'Downloads\Fullychop - Rap n Clap (Official Music Video).mp3' }
python tools/trailer/voice.py
if ($LASTEXITCODE -eq 0) { python tools/trailer/edit.py all }
Remove-Item Env:FISH_API_KEY
