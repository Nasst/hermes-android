# Compila Olimpo, corre sus tests e instala la versión de desarrollo por ADB
# (inalámbrico o emulador). Uso:
#   .\probar-inalambrico.ps1 [IP:PUERTO_DEL_TELEFONO]
# Sin argumento usa el primer dispositivo ya conectado por ADB.
param([string]$Destino = $env:OLIMPO_DISPOSITIVO)

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (Test-Path "C:\Program Files\Java\jdk-25.0.2") { $env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.2" }

$adb = (Get-Command adb -ErrorAction SilentlyContinue)?.Source
if (-not $adb -and (Test-Path "local.properties")) {
    $linea = Get-Content "local.properties" | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
    if ($linea) {
        $sdk = ($linea -replace '^sdk\.dir=', '') -replace '\\\\', '\' -replace '\\:', ':' -replace '\\', '\'
        $candidato = Join-Path $sdk "platform-tools\adb.exe"
        if (Test-Path $candidato) { $adb = $candidato }
    }
}
if (-not $adb) { throw "Falta adb en PATH y no pude deducirlo de local.properties." }

$serial = $Destino
if ($Destino -and $Destino.Contains(":")) {
    & $adb connect $Destino | Out-Null
}
if (-not $serial) {
    $primero = (& $adb devices) | Select-Object -Skip 1 | Where-Object { $_ -match '^(\S+)\s+device$' } | Select-Object -First 1
    if ($primero -and $primero -match '^(\S+)') { $serial = $Matches[1] }
}
if (-not $serial) {
    throw "No hay dispositivo ADB conectado. Activá Depuración inalámbrica y pasá IP:PUERTO."
}

& .\gradlew.bat --no-daemon :olimpo:testDevDebugUnitTest :olimpo:assembleDevDebug *> build.log
if ($LASTEXITCODE -ne 0) {
    Get-Content build.log | Select-String -Pattern '^e:|FAILED|went wrong|AssertionError|BUILD' -Context 0,3 | Select-Object -First 60
    exit 1
}
$apk = "olimpo\build\outputs\apk\dev\debug\olimpo-dev-debug.apk"
& $adb -s $serial install -r $apk | Out-Null
if ($LASTEXITCODE -ne 0) {
    & $adb -s $serial install -r $apk
    if ($LASTEXITCODE -ne 0) { exit 1 }
}
& $adb -s $serial shell am start -n ar.casa.olimpo.dev/ar.casa.olimpo.MainActivity | Out-Null
Write-Output "Olimpo dev instalado en $serial (tests OK)."
