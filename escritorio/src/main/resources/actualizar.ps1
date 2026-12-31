# Cambia la app instalada por la versión nueva, con la app ya cerrada. Si la nueva no abre, vuelve la anterior.
param([int]$Id, [string]$Instalada, [string]$Nueva, [string]$Datos, [string]$Version)
$ErrorActionPreference = 'Stop'
$anterior = "$Instalada.anterior"
$marca = Join-Path $Datos 'actualizando'
$movida = $false
function Mover($de, $a) {
    for ($i = 0; ; $i++) {
        try { [IO.Directory]::Move($de, $a); return } catch { if ($i -ge 60) { throw }; Start-Sleep -Milliseconds 250 }
    }
}
function Borrar($que) { if (Test-Path -LiteralPath $que) { Remove-Item -LiteralPath $que -Recurse -Force -ErrorAction SilentlyContinue } }
function Volver {
    Get-Process Olimpo -ErrorAction SilentlyContinue | Where-Object { $_.Path -like "$Instalada\*" } | Stop-Process -Force
    Set-Content -LiteralPath (Join-Path $Datos 'version-fallida') $Version -NoNewline
    if (Test-Path -LiteralPath $anterior) {
        if (Test-Path -LiteralPath $Instalada) { Mover $Instalada "$Instalada.fallida" }
        Mover $anterior $Instalada
    }
    Borrar "$Instalada.fallida"
    Borrar $marca
}
try {
    Wait-Process -Id $Id -Timeout 30 -ErrorAction SilentlyContinue
    if (Test-Path -LiteralPath $anterior) { Remove-Item -LiteralPath $anterior -Recurse -Force }
    Set-Content -LiteralPath $marca $Version -NoNewline
    Mover $Instalada $anterior
    $movida = $true
    Mover $Nueva $Instalada
    Start-Process -FilePath "$Instalada\Olimpo.exe" -WorkingDirectory $Instalada
    # La app borra la marca cuando ya se dibujó.
    for ($i = 0; $i -lt 60 -and (Test-Path -LiteralPath $marca); $i++) {
        Start-Sleep -Seconds 1
        if ($i -ge 5 -and -not (Get-Process Olimpo -ErrorAction SilentlyContinue | Where-Object { $_.Path -like "$Instalada\*" })) { break }
    }
    if (Test-Path -LiteralPath $marca) { throw 'La versión nueva no abrió.' }
    Borrar $anterior
} catch {
    Set-Content -LiteralPath (Join-Path $Datos 'actualizacion.log') -Encoding utf8 "$(Get-Date -Format s) $Version $_"
    # Si no se llegó a mover, la instalada es la buena: lo que haya en .anterior son restos.
    if ($movida) { Volver } else { Borrar $marca }
    Start-Process -FilePath "$Instalada\Olimpo.exe" -WorkingDirectory $Instalada
}
