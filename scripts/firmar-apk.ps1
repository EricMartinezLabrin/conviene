param(
    [string]$KeystorePath = (Join-Path $env:USERPROFILE 'conviene-release.jks'),
    [string]$KeyAlias = 'conviene-release',
    [string]$SdkPath = (Join-Path $env:LOCALAPPDATA 'Android/Sdk'),
    [string]$JavaPath = 'C:/Program Files/Android/Android Studio/jbr/bin/java.exe'
)
$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot -Parent
$taskApkDirectory = Join-Path $taskRoot 'app/build/outputs/apk/direct'
$taskUnsigned = Join-Path $taskApkDirectory 'app-direct-unsigned.apk'
$taskMetadata = Get-Content -LiteralPath (Join-Path $taskApkDirectory 'output-metadata.json') -Raw | ConvertFrom-Json
$taskVersion = $taskMetadata.elements[0].versionName
if ($taskVersion -notmatch '^[A-Za-z0-9._-]+$') { throw 'Nombre de version no valido para el archivo APK.' }
$taskSigned = Join-Path $taskApkDirectory ('conviene-' + $taskVersion + '.apk')
$taskTemporary = Join-Path $taskApkDirectory 'conviene-signing.apk'
$taskSigner = Join-Path $SdkPath 'build-tools/36.0.0/lib/apksigner.jar'
foreach ($taskRequired in @($taskUnsigned, $taskSigner, $KeystorePath, $JavaPath)) {
    if (!(Test-Path -LiteralPath $taskRequired -PathType Leaf)) { throw ('No existe: ' + $taskRequired) }
    if ($taskRequired.Contains('"')) { throw 'Ruta no valida.' }
}
if ($KeyAlias -notmatch '^[A-Za-z0-9._-]+$') { throw 'Alias no valido.' }
if (Test-Path -LiteralPath $taskSigned) { throw ('Ya existe un APK firmado. Conserva ese archivo antes de volver a firmar: ' + $taskSigned) }
if (Test-Path -LiteralPath $taskTemporary) { throw 'Hay una firma anterior incompleta. Revisa conviene-signing.apk antes de continuar.' }

Write-Host 'Firma local de Conviene. La contrasena no se enviara al chat ni se guardara en archivos.'
Write-Host ('Almacen: ' + $KeystorePath)
Write-Host ('Alias: ' + $KeyAlias)
$taskPassword = Read-Host 'Contrasena que elegiste al crear la clave' -AsSecureString
$taskPointer = [IntPtr]::Zero
$taskProcess = $null
$taskWriter = $null
try {
    $taskInfo = New-Object System.Diagnostics.ProcessStartInfo
    $taskInfo.FileName = $JavaPath
    $taskInfo.Arguments = '-jar "' + $taskSigner + '" sign --ks "' + $KeystorePath + '" --ks-key-alias ' + $KeyAlias + ' --ks-pass stdin --key-pass stdin --pass-encoding utf-8 --out "' + $taskTemporary + '" "' + $taskUnsigned + '"'
    $taskInfo.UseShellExecute = $false
    $taskInfo.RedirectStandardInput = $true
    $taskProcess = [System.Diagnostics.Process]::Start($taskInfo)
    $taskWriter = [System.IO.StreamWriter]::new($taskProcess.StandardInput.BaseStream, [System.Text.UTF8Encoding]::new($false))
    $taskPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($taskPassword)
    $taskPlainPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($taskPointer)
    $taskWriter.WriteLine($taskPlainPassword)
    $taskWriter.WriteLine($taskPlainPassword)
    $taskWriter.Dispose()
    $taskPlainPassword = $null
    $taskProcess.WaitForExit()
    if ($taskProcess.ExitCode -ne 0) { throw 'No se pudo firmar. Comprueba la contrasena y el alias.' }
    & $JavaPath -jar $taskSigner verify --verbose --print-certs $taskTemporary
    if ($LASTEXITCODE -ne 0) { throw 'La verificacion de la firma fallo.' }
    Move-Item -LiteralPath $taskTemporary -Destination $taskSigned
    Write-Host ('APK firmado y verificado: ' + $taskSigned) -ForegroundColor Green
    Write-Host ('SHA256: ' + (Get-FileHash -LiteralPath $taskSigned -Algorithm SHA256).Hash)
} finally {
    $taskPlainPassword = $null
    if ($taskPointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($taskPointer) }
    $taskPassword.Dispose()
    if ($null -ne $taskWriter) { $taskWriter.Dispose() }
    if ($null -ne $taskProcess) { $taskProcess.Dispose() }
    if (Test-Path -LiteralPath $taskTemporary) { Remove-Item -LiteralPath $taskTemporary }
}
