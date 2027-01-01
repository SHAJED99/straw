# Builds the signed APKs of a GitHub release into build\release. It asks for the key's passwords and stores nothing.
#   powershell -ExecutionPolicy Bypass -File tool\build_release.ps1 -Keystore D:\path\to\release.jks
param([Parameter(Mandatory)][string]$Keystore, [string]$Alias)
$ErrorActionPreference = 'Stop'
$Keystore = (Resolve-Path $Keystore).Path
Set-Location (Split-Path $PSScriptRoot)
# The public certificate of every Straw release. Android refuses an update that was signed with another key.
$certificate = '5bd0e642fafe37b1dfccfe12e5ec57ddabc4e11d2235fa64dedef149f5871802'

function Read-Secret($question) {
    $secret = Read-Host $question -AsSecureString
    $text = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($text) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($text) }
}
function Invoke-Checked($what, [scriptblock]$run) { & $run; if ($LASTEXITCODE -ne 0) { throw "$what failed" } }

if (git status --porcelain) { throw 'Commit your changes first: a release is built from a commit.' }
$version = (Select-String '^version: ([0-9.]+)' pubspec.yaml).Matches[0].Groups[1].Value
if (-not $Alias) { $Alias = Read-Host 'Name (alias) of the key' }
$tools = Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" | Sort-Object { [version]($_.Name -replace '-.*') } | Select-Object -Last 1
$out = "build\release\$version"
if (Test-Path $out) { Remove-Item $out -Recurse }
New-Item -ItemType Directory -Force $out | Out-Null
try {
    $env:STRAW_KEYSTORE = $Keystore
    $env:STRAW_KEY_ALIAS = $Alias
    $env:STRAW_STORE_PASSWORD = Read-Secret 'Password of the key file'
    $env:STRAW_KEY_PASSWORD = Read-Secret 'Password of the key (Enter when it is the same)'
    if (-not $env:STRAW_KEY_PASSWORD) { $env:STRAW_KEY_PASSWORD = $env:STRAW_STORE_PASSWORD }
    Invoke-Checked 'The build for each CPU' { flutter build apk --release --split-per-abi }
    foreach ($abi in 'arm64-v8a', 'armeabi-v7a', 'x86_64') {
        Copy-Item "build\app\outputs\flutter-apk\app-$abi-release.apk" "$out\straw-$version-$abi.apk"
    }
    Invoke-Checked 'The universal build' { flutter build apk --release }
    Copy-Item 'build\app\outputs\flutter-apk\app-release.apk' "$out\straw-$version-universal.apk"
} finally {
    # A Gradle left running keeps the passwords in its memory.
    'STRAW_KEYSTORE', 'STRAW_KEY_ALIAS', 'STRAW_STORE_PASSWORD', 'STRAW_KEY_PASSWORD' | ForEach-Object { Remove-Item "env:$_" -ErrorAction SilentlyContinue }
    if (Test-Path android\gradlew.bat) {
        Push-Location android; .\gradlew.bat --stop | Out-Null; Pop-Location
        if ($LASTEXITCODE -ne 0) { Write-Warning 'Gradle may still be running with the passwords in its memory. Restart the PC to be sure.' }
    }
}
$sums = foreach ($apk in Get-ChildItem $out -Filter *.apk) {
    $signer = & "$($tools.FullName)\apksigner.bat" verify --print-certs $apk.FullName
    if ($LASTEXITCODE -ne 0) { throw "$($apk.Name) is not signed properly" }
    $signers = @($signer | Select-String 'certificate SHA-256 digest: ([0-9a-f]{64})\s*$' | ForEach-Object { $_.Matches[0].Groups[1].Value } | Sort-Object -Unique)
    if ($signers.Count -ne 1 -or $signers[0] -ne $certificate) { throw "$($apk.Name) is signed with another key than the earlier releases" }
    if ($apk.Name -notlike '*universal*' -and $apk.Length -ge 60MB) { throw "$($apk.Name) is larger than 60 MB" }
    "$((Get-FileHash $apk.FullName -Algorithm SHA256).Hash.ToLower())  $($apk.Name)"
}
# Without a byte order mark and with Unix line ends, as Straw and sha256sum read it.
[IO.File]::WriteAllText("$PWD\$out\SHA256SUMS.txt", ($sums -join "`n") + "`n")
$sums
"Straw $version is ready in $PWD\$out. Nothing was published."
