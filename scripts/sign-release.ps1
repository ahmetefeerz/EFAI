# EfAi release signing.
# 1) Creates the Play upload key once (outside the repository) if it does not exist.
# 2) Builds the signed release APK and AAB, pointed at the given backend.
# The password is typed by you, held only in this process's memory and never written to disk.
param(
    [string]$BackendUrl = "https://efai-proxy.vercel.app",
    [string]$KeyDir = "$env:USERPROFILE\EfAi-keys",
    [string]$Alias = "efai-upload"
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$env:JAVA_HOME = "C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.3\jbr"
$keytool = Join-Path $env:JAVA_HOME "bin\keytool.exe"
$ks = Join-Path $KeyDir "efai-upload.jks"

if (-not (Test-Path $ks)) {
    New-Item -ItemType Directory -Force $KeyDir | Out-Null
    Write-Host ""
    Write-Host "Creating the Play upload key: $ks" -ForegroundColor Cyan
    Write-Host "keytool will ask for a password (at least 8 characters). Write it down; it cannot be recovered." -ForegroundColor Yellow
    Write-Host "Use only English letters and digits (no ı, ş, ğ, ü, ö, ç). Typed characters are not shown; that is normal." -ForegroundColor Yellow
    & $keytool -genkeypair -v -storetype PKCS12 -keystore $ks -alias $Alias -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Ahmet Efe Erzurum, O=EfAi, C=TR"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

# keystore.properties holds only the path and alias (no passwords). It is gitignored.
$propsPath = Join-Path $root "keystore.properties"
@("storeFile=$($ks -replace '\\','/')", "keyAlias=$Alias") | Set-Content -Encoding ascii $propsPath

Write-Host ""
# Check the password against the key before building, with a few tries.
$plain = $null
for ($try = 1; $try -le 3; $try++) {
    $sec = Read-Host "Upload key password (attempt $try/3)" -AsSecureString
    $candidate = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec))
    $env:EFAI_CHECK_PW = $candidate
    & $keytool -list -keystore $ks -alias $Alias -storepass:env EFAI_CHECK_PW *> $null
    $ok = ($LASTEXITCODE -eq 0)
    Remove-Item Env:EFAI_CHECK_PW -ErrorAction SilentlyContinue
    if ($ok) { $plain = $candidate; Write-Host "Password OK." -ForegroundColor Green; break }
    Write-Host "Wrong password for $ks." -ForegroundColor Red
}
if (-not $plain) {
    Write-Host ""
    Write-Host "Still wrong after 3 tries. Do NOT delete ${ks}: builds signed with it are already on Google Play" -ForegroundColor Yellow
    Write-Host "(closed test, 0.2.2). If the password is lost, request an upload key reset in Play Console" -ForegroundColor Yellow
    Write-Host "(Setup > App signing) instead of creating a new key." -ForegroundColor Yellow
    Write-Host "Tip: use only English letters and digits (no ı, ş, ğ, ü, ö, ç) to avoid keyboard encoding issues." -ForegroundColor Yellow
    exit 1
}
try {
    $env:EFAI_STORE_PASSWORD = $plain
    $env:EFAI_KEY_PASSWORD = $plain
    Push-Location $root
    & .\gradlew.bat --console=plain "-Pefai.backendUrl=$BackendUrl" :app:assembleRelease :app:bundleRelease
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
} finally {
    Remove-Item Env:EFAI_STORE_PASSWORD, Env:EFAI_KEY_PASSWORD -ErrorAction SilentlyContinue
    $plain = $null
    Pop-Location
}

$ver = (Select-String -Path (Join-Path $root "app\build.gradle.kts") -Pattern 'versionName = "([^"]+)"').Matches[0].Groups[1].Value
$out = Join-Path $root "release"
Copy-Item (Join-Path $root "app\build\outputs\apk\release\app-release.apk") (Join-Path $out "EfAi-$ver-release.apk") -Force
Copy-Item (Join-Path $root "app\build\outputs\bundle\release\app-release.aab") (Join-Path $out "EfAi-$ver-release.aab") -Force
Write-Host ""
Write-Host "Done:" -ForegroundColor Green
Write-Host "  $out\EfAi-$ver-release.apk"
Write-Host "  $out\EfAi-$ver-release.aab"
Write-Host "Back up $ks and its password somewhere safe (not in git)." -ForegroundColor Yellow
