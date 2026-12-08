param(
    [Parameter(Mandatory)]
    [string] $MavenRepository,
    [string] $Maven = 'mvn'
)

$ErrorActionPreference = 'Stop'
$dependencies = @(
    'com/hikvision/ga/artemis-http-client/1.1.3/artemis-http-client-1.1.3.jar'
    'org/apache/httpcomponents/httpclient/4.5.9/httpclient-4.5.9.jar'
    'org/apache/httpcomponents/httpcore/4.4.11/httpcore-4.4.11.jar'
    'commons-codec/commons-codec/1.11/commons-codec-1.11.jar'
    'commons-logging/commons-logging/1.2/commons-logging-1.2.jar'
    'org/apache/commons/commons-lang3/3.1/commons-lang3-3.1.jar'
    'ch/qos/logback/logback-classic/1.1.3/logback-classic-1.1.3.jar'
    'ch/qos/logback/logback-core/1.1.3/logback-core-1.1.3.jar'
    'org/slf4j/slf4j-api/1.7.7/slf4j-api-1.7.7.jar'
)
$repository = (Resolve-Path -LiteralPath $MavenRepository).Path
$classpath = ($dependencies | ForEach-Object {
    $jar = Join-Path $repository $_
    if (-not (Test-Path -LiteralPath $jar -PathType Leaf)) {
        throw "Missing SDK dependency: $jar"
    }
    $jar
}) -join [IO.Path]::PathSeparator

Push-Location (Join-Path $PSScriptRoot '../../..')
try {
    & $Maven '-o' "-Dmaven.repo.local=$repository" '-pl' 'api-connector-runtime' '-am' `
        '-Dtest=ArtemisHostSimulatorTest' '-Dsurefire.failIfNoSpecifiedTests=false' `
        "-Dartemis.sdkClasspath=$classpath" 'test'
    $result = $LASTEXITCODE
} finally {
    Pop-Location
}
exit $result
