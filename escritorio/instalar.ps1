# Compila Olimpo para Windows, lo copia a los programas de este usuario y lo deja en el menú Inicio.
# No toca los ajustes ni el token (%APPDATA%\Olimpo). Para actualizar, volver a correrlo.
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot
$jdk = 'C:\Program Files\Java\jdk-25.0.2'
if (Test-Path $jdk) { $env:JAVA_HOME = $jdk }
& "$raiz\gradlew.bat" -p $raiz ':escritorio:createDistributable'
if ($LASTEXITCODE) { throw 'No compiló.' }
$destino = Join-Path $env:LOCALAPPDATA 'Programs\Olimpo'
Get-Process Olimpo -ErrorAction SilentlyContinue | Where-Object { $_.Path -like "$destino\*" } | Stop-Process -Force
robocopy "$PSScriptRoot\build\compose\binaries\main\app\Olimpo" $destino /MIR /R:5 /W:1 /NFL /NDL /NJH /NJS /NP | Out-Null
if ($LASTEXITCODE -ge 8) { throw 'No se pudo copiar.' }
$acceso = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Programs')) 'Olimpo.lnk'))
$acceso.TargetPath = "$destino\Olimpo.exe"
$acceso.Save()
"Listo: buscá «Olimpo» en el menú Inicio."
