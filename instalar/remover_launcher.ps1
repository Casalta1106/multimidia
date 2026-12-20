# Remove o Fluence Launcher e devolve a tela inicial original da central.
$base = $PSScriptRoot
$adb = $null
foreach ($c in @((Join-Path $base "platform-tools\adb.exe"), (Join-Path (Split-Path $base -Parent) "ADB_Central\platform-tools\adb.exe"))) {
    if (Test-Path $c) { $adb = $c; break }
}
if (-not $adb) { Write-Host "Rode primeiro o 1_INSTALAR (ele baixa o ADB)." -ForegroundColor Red; Read-Host "Enter"; exit 1 }
$ip = Read-Host "IP da central"
& $adb connect "$ip`:9876"
& $adb -s "$ip`:9876" uninstall com.fluence.launcher
& $adb -s "$ip`:9876" shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
& $adb disconnect "$ip`:9876" | Out-Null
Write-Host "Launcher removido. A central volta para a tela inicial original." -ForegroundColor Green
Read-Host "Enter para fechar"
