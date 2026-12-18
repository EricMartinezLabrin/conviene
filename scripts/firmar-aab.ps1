param(
    [string]$VersionName = '1.0.6',
    [string]$KeystorePath = (Join-Path $env:USERPROFILE 'conviene-release.jks'),
    [string]$KeyAlias = 'conviene-release',
    [string]$JavaHome = (Join-Path $env:USERPROFILE '.gradle/jdks/eclipse_adoptium-17-amd64-windows.2'),
    [string]$ReferenceAab = 'app/build/outputs/bundle/release/conviene-1.0.4-upload.aab'
)
$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot -Parent
if ($VersionName -notmatch '^[A-Za-z0-9._-]+$') { throw 'Version no valida.' }
$taskDirectory = Join-Path $taskRoot 'app/build/outputs/bundle/release'
$taskUnsigned = Join-Path $taskDirectory "conviene-$VersionName-unsigned.aab"
$taskSigned = Join-Path $taskDirectory "conviene-$VersionName-upload.aab"
$taskTemporary = Join-Path $taskDirectory "conviene-$VersionName-signing.aab"
$taskSigner = Join-Path $JavaHome 'bin/jarsigner.exe'
$taskKeytool = Join-Path $JavaHome 'bin/keytool.exe'
if (![IO.Path]::IsPathRooted($ReferenceAab)) { $ReferenceAab = Join-Path $taskRoot $ReferenceAab }
foreach ($taskFile in @($taskUnsigned, $KeystorePath, $taskSigner, $taskKeytool, $ReferenceAab)) {
    if (!(Test-Path -LiteralPath $taskFile -PathType Leaf)) { throw "No existe: $taskFile" }
}
foreach ($taskOutput in @($taskSigned, $taskTemporary)) {
    if (Test-Path -LiteralPath $taskOutput) { throw "Ya existe: $taskOutput. No se sobrescribio." }
}
function Get-TaskCertificateFingerprint([string]$Bundle) {
    $taskCertificate = & $taskKeytool '-J-Duser.language=en' -printcert -jarfile $Bundle 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo leer el certificado del AAB.' }
    $taskMatch = [regex]::Match(($taskCertificate -join "`n"), 'SHA256:\s*([A-Fa-f0-9:]+)')
    if (!$taskMatch.Success) { throw 'No se encontro la huella SHA256 del certificado.' }
    return $taskMatch.Groups[1].Value.ToUpperInvariant()
}
$taskExpected = Get-TaskCertificateFingerprint $ReferenceAab
Write-Host 'Firma local del AAB. Escribe la contrasena cuando Java la solicite.'
Write-Host 'La contrasena no se guarda ni debe enviarse al chat.'
try {
    & $taskSigner -keystore $KeystorePath -signedjar $taskTemporary $taskUnsigned $KeyAlias
    if ($LASTEXITCODE -ne 0) { throw 'No se completo la firma. Comprueba contrasena y alias.' }
    & $taskSigner -verify $taskTemporary
    if ($LASTEXITCODE -ne 0) { throw 'La verificacion de la firma fallo.' }
    if ((Get-TaskCertificateFingerprint $taskTemporary) -ne $taskExpected) {
        throw 'El certificado no coincide con el AAB de publicacion anterior.'
    }
    Move-Item -LiteralPath $taskTemporary -Destination $taskSigned
    Write-Host "AAB firmado y certificado comprobado: $taskSigned" -ForegroundColor Green
    Write-Host ('SHA256 del archivo: ' + (Get-FileHash -LiteralPath $taskSigned -Algorithm SHA256).Hash)
} finally {
    if (Test-Path -LiteralPath $taskTemporary) { Remove-Item -LiteralPath $taskTemporary }
}
