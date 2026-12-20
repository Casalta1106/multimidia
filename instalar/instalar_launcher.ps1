# Instala o Fluence Launcher na central pelo Wi-Fi (ADB na porta 9876).
$ErrorActionPreference = "Continue"
$base = $PSScriptRoot
$pkg = "com.fluence.launcher"
$apk = Join-Path $base "FluenceLauncher.apk"

function Titulo($t) { Write-Host ""; Write-Host "==== $t ====" -ForegroundColor Cyan }

# Usa o ADB já baixado pela pasta ADB_Central, ou baixa um novo aqui.
$adb = $null
foreach ($c in @((Join-Path $base "platform-tools\adb.exe"), (Join-Path (Split-Path $base -Parent) "ADB_Central\platform-tools\adb.exe"))) {
    if (Test-Path $c) { $adb = $c; break }
}
if (-not $adb) {
    Titulo "Baixando o ADB oficial do Google"
    $zip = Join-Path $base "platform-tools.zip"
    Invoke-WebRequest -Uri "https://dl.google.com/android/repository/platform-tools-latest-windows.zip" -OutFile $zip -UseBasicParsing
    Expand-Archive -Path $zip -DestinationPath $base -Force; Remove-Item $zip
    $adb = Join-Path $base "platform-tools\adb.exe"
}
if (-not (Test-Path $apk)) { Write-Host "Nao achei o FluenceLauncher.apk nesta pasta." -ForegroundColor Red; Read-Host "Enter para sair"; exit 1 }

Titulo "Conectando na central"
$ip = Read-Host "IP da central (Configuracoes > Wi-Fi > rede conectada)"
$alvo = "$ip`:9876"
$r = & $adb connect $alvo 2>&1 | Out-String
Write-Host $r.Trim()
if ($r -notmatch "connected to") { Write-Host "Nao conectou. Confira se estao na mesma rede." -ForegroundColor Red; Read-Host "Enter para sair"; exit 1 }
$d = @("-s", $alvo)

Titulo "Instalando"
& $adb @d install -r -g $apk

Titulo "Liberando permissoes"
& $adb @d shell pm grant $pkg android.permission.READ_LOGS
& $adb @d shell pm grant $pkg android.permission.ACCESS_FINE_LOCATION
& $adb @d shell appops set $pkg GET_USAGE_STATS allow
& $adb @d shell cmd notification allow_listener "$pkg/$pkg.MediaListener"
& $adb @d shell settings put global enable_freeform_support 1
& $adb @d shell settings put global force_resizable_activities 1

Titulo "Definindo como tela inicial"
& $adb @d shell cmd package set-home-activity "$pkg/.MainActivity"
& $adb @d shell am force-stop $pkg
& $adb @d shell am start -a android.intent.action.MAIN -c android.intent.category.HOME

& $adb disconnect $alvo | Out-Null
Write-Host ""
Write-Host "Pronto! Se a central ainda abrir a tela antiga, va em Configuracoes > Apps > Apps padrao > Tela inicial e escolha 'Fluence'." -ForegroundColor Green
Read-Host "Enter para fechar"
