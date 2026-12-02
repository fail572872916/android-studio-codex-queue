param(
    [string]$IdeHome = $env:ANDROID_STUDIO_HOME
)
$ErrorActionPreference = 'Stop'
if ([string]::IsNullOrWhiteSpace($IdeHome)) { throw 'Pass -IdeHome with the Android Studio installation directory, or set ANDROID_STUDIO_HOME.' }
$IdeHome = (Resolve-Path -LiteralPath $IdeHome).ProviderPath
$ide = Get-Content -LiteralPath (Join-Path $IdeHome 'product-info.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$expectedBuild = 'AI-262.10968.63.2623.17021952'
if ("$($ide.productCode)-$($ide.buildNumber)" -ne $expectedBuild) { throw "This candidate requires Android Studio build $expectedBuild." }
$sourceRoot = $PSScriptRoot
$resources = Join-Path $sourceRoot 'src\main\resources'
$manifest = [xml](Get-Content -LiteralPath (Join-Path $resources 'META-INF\plugin.xml') -Raw -Encoding UTF8)
$version = $manifest.'idea-plugin'.version
$buildRoot = Join-Path (Join-Path $sourceRoot 'build') ([guid]::NewGuid().ToString('N'))
$classes = Join-Path $buildRoot 'classes'
$testClasses = Join-Path $buildRoot 'test-classes'
$pluginRoot = Join-Path $buildRoot 'acp-session-diagnostics'
$pluginLib = Join-Path $pluginRoot 'lib'
$compiler = Join-Path $IdeHome 'jbr\bin\javac.exe'
$java = Join-Path $IdeHome 'jbr\bin\java.exe'
$jar = Join-Path $IdeHome 'jbr\bin\jar.exe'
$nativePlugin = Join-Path $IdeHome 'plugins\gemini\lib\aiplugin.jar'
foreach ($required in @($compiler, $java, $jar, $nativePlugin)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) { throw "Required local SDK file missing: $required" }
}
New-Item -ItemType Directory -Path $classes, $testClasses, $pluginLib | Out-Null
$sdkClasspath = (Join-Path $IdeHome 'lib\*') + ';' + (Join-Path $IdeHome 'plugins\gemini\lib\*')
$sources = @(Get-ChildItem -LiteralPath (Join-Path $sourceRoot 'src\main\java') -Recurse -Filter '*.java' | ForEach-Object FullName)
& $compiler '--release' '21' '-encoding' 'UTF-8' '-proc:none' '-classpath' $sdkClasspath '-d' $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Plugin compilation failed.' }
$tests = @(Get-ChildItem -LiteralPath (Join-Path $sourceRoot 'src\test\java') -Recurse -Filter '*.java' | ForEach-Object FullName)
& $compiler '--release' '21' '-encoding' 'UTF-8' '-proc:none' '-classpath' ($classes + ';' + $sdkClasspath) '-d' $testClasses @tests
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed.' }
foreach ($test in @('ObservationStateTest', 'SingleSubmissionStateTest', 'SuspendCallBridgeTest', 'FixedQueueStateTest', 'SerialQueueStateTest', 'SessionPinStateTest', 'BuiltInQueueTest', 'BatchQueueStateTest', 'ProjectQueueIntegrationTest', 'WindowHoldTest', 'QueueUxTest', 'TaskFilesTest', 'ProjectFilesActionTest', 'PanelLayoutReview')) {
    & $java '-Djava.awt.headless=true' '-classpath' ($classes + ';' + $testClasses + ';' + $sdkClasspath) ('local.acp.diagnostics.' + $test)
    if ($LASTEXITCODE -ne 0) { throw "Checks failed: $test" }
}
& $java '-Djava.awt.headless=false' '-classpath' ($classes + ';' + $testClasses + ';' + $sdkClasspath) 'local.acp.diagnostics.WindowOwnerTest'
if ($LASTEXITCODE -ne 0) { throw 'AWT window owner checks failed.' }
$pluginJar = Join-Path $pluginLib 'acp-session-diagnostics.jar'
& $jar '--create' '--file' $pluginJar '-C' $classes '.' '-C' $resources '.'
if ($LASTEXITCODE -ne 0) { throw 'JAR packaging failed.' }
$zip = Join-Path $buildRoot "acp-session-diagnostics-$version.zip"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::Open($zip, [System.IO.Compression.ZipArchiveMode]::Create)
try {
    [void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $pluginJar,
            'acp-session-diagnostics/lib/acp-session-diagnostics.jar', [System.IO.Compression.CompressionLevel]::Optimal)
} finally { $archive.Dispose() }
Write-Output "PLUGIN_ZIP=$zip"
Write-Output "PLUGIN_JAR=$pluginJar"
Write-Output 'Build and local regression tests passed. This script does not load the plugin in the IDE.'
