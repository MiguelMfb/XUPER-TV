param([switch]$CheckOnly)
$ErrorActionPreference='Stop'
$localTools=Join-Path $PSScriptRoot '../../work/toolchain.ps1'
if(Test-Path -LiteralPath $localTools){. $localTools}
if(-not(Get-Command cargo -ErrorAction SilentlyContinue)){throw 'Instala Rust y añade cargo al PATH; consulta README.md.'}
Push-Location $PSScriptRoot
try {
    cargo test --manifest-path native/Cargo.toml --locked --lib
    if($LASTEXITCODE -ne 0){throw 'Fallaron las pruebas de Rust.'}
    $tasks=if($CheckOnly){@('app:testDebugUnitTest')}else{@('app:testDebugUnitTest','app:assembleRelease')}
    $gradleArgs=@($tasks)
    if($env:XUPER_GRADLE_CACHE){$gradleArgs+=@('--project-cache-dir',$env:XUPER_GRADLE_CACHE)}
    $gradleArgs+='--console=plain'
    & ./gradlew.bat @gradleArgs
    if($LASTEXITCODE -ne 0){throw 'Gradle no terminó correctamente.'}
} finally {Pop-Location}
