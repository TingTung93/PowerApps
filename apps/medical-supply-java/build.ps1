param(
    [switch]$SkipTests,
    [switch]$SkipFrontend,
    [string]$OutputDirectory = "dist",
    [string]$Version = "0.1.0"
)
$ErrorActionPreference = "Stop"
$projectRoot = $PSScriptRoot
$buildRoot = Join-Path $projectRoot "build"
$classes = Join-Path $buildRoot "classes"
$testClasses = Join-Path $buildRoot "test-classes"
$libRoot = Join-Path $projectRoot "lib"
$dependencies = @(
    @{ Name = "sqlite-jdbc-3.53.1.0.jar"; Sha256 = "28aceecfcc9535645bd19fa988385703c7b89982c1506a6855f5942b4032eca6" },
    @{ Name = "slf4j-api-2.0.17.jar"; Sha256 = "7b751d952061954d5abfed7181c1f645d336091b679891591d63329c622eb832" },
    @{ Name = "slf4j-nop-2.0.17.jar"; Sha256 = "3716f83649ec66161a2edefd4f49df34d1dd1c51cdcf941996c6987260f0a829" }
)
$runtimeJars = @()
foreach ($dependency in $dependencies) {
    $dependencyPath = Join-Path $libRoot $dependency.Name
    if (-not (Test-Path -LiteralPath $dependencyPath)) { throw "Missing runtime dependency: $($dependency.Name)" }
    $actualHash = (Get-FileHash -LiteralPath $dependencyPath -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualHash -ne $dependency.Sha256) { throw "Runtime dependency checksum failed: $($dependency.Name)" }
    $runtimeJars += $dependencyPath
}
$unexpectedJars = Get-ChildItem -Path $libRoot -Filter *.jar | Where-Object { $_.Name -notin $dependencies.Name }
if ($unexpectedJars) { throw "Unexpected runtime dependency: $($unexpectedJars.Name -join ', ')" }
$dependencyClasspath = $runtimeJars -join ';'
$dist = if ([System.IO.Path]::IsPathRooted($OutputDirectory)) { [System.IO.Path]::GetFullPath($OutputDirectory) } else { [System.IO.Path]::GetFullPath((Join-Path $projectRoot $OutputDirectory)) }
if (Test-Path $buildRoot) { Remove-Item -LiteralPath $buildRoot -Recurse -Force }
if (Test-Path $dist) { Remove-Item -LiteralPath $dist -Recurse -Force }
New-Item -ItemType Directory -Path $classes | Out-Null
New-Item -ItemType Directory -Path $testClasses | Out-Null
New-Item -ItemType Directory -Path $dist | Out-Null
if (-not $SkipFrontend) {
    $frontendRoot = Join-Path $projectRoot "frontend"
    if (-not (Test-Path (Join-Path $frontendRoot "node_modules"))) {
        Push-Location $frontendRoot
        try {
            & npm install
            if ($LASTEXITCODE -ne 0) { throw "npm install failed." }
        } finally {
            Pop-Location
        }
    }
    Push-Location $frontendRoot
    try {
        & npm run build
        if ($LASTEXITCODE -ne 0) { throw "Frontend build failed." }
    } finally {
        Pop-Location
    }
    Copy-Item -LiteralPath (Join-Path $projectRoot "END-USER-GUIDE.html") -Destination (Join-Path $projectRoot "src\main\resources\web\END-USER-GUIDE.html") -Force
    Copy-Item -LiteralPath (Join-Path $projectRoot "QUICK-REFERENCE.html") -Destination (Join-Path $projectRoot "src\main\resources\web\QUICK-REFERENCE.html") -Force
}
$mainSources = Get-ChildItem -Path (Join-Path $projectRoot "src\main\java") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& javac --release 8 -encoding UTF-8 -cp $dependencyClasspath -d $classes $mainSources
if ($LASTEXITCODE -ne 0) { throw "Main compilation failed." }
$resources = Join-Path $projectRoot "src\main\resources"
if (Test-Path $resources) {
    Copy-Item -Path (Join-Path $resources "*") -Destination $classes -Recurse -Force
}
$testJavaRoot = Join-Path $projectRoot "src\test\java"
if (Test-Path $testJavaRoot) {
    $testSources = Get-ChildItem -Path $testJavaRoot -Recurse -Filter *.java | ForEach-Object { $_.FullName }
    & javac --release 8 -encoding UTF-8 -cp "$classes;$dependencyClasspath" -d $testClasses $testSources
    if ($LASTEXITCODE -ne 0) { throw "Test compilation failed." }
    if (-not $SkipTests) {
        $tests = Get-ChildItem -Path $testClasses -Recurse -Filter *Test.class | ForEach-Object { $_.FullName.Substring($testClasses.Length + 1).Replace('\','.').Replace('.class','') }
        foreach ($t in $tests) { & java -cp "$classes;$testClasses;$dependencyClasspath" $t; if ($LASTEXITCODE -ne 0) { throw "Test failed: $t" } }
    }
}
$manifest = Join-Path $buildRoot "MANIFEST.MF"
$manifestClasspath = ($dependencies | ForEach-Object { "lib/$($_.Name)" }) -join ' '
@("Manifest-Version: 1.0", "Main-Class: org.medsupply.MedicalSupplyApp", "Class-Path: $manifestClasspath", "Implementation-Title: Medical Supply RC", "Implementation-Version: $Version", "") | Set-Content -LiteralPath $manifest -Encoding ascii
$jar = Join-Path $dist "MedicalSupply-RC.jar"
# Locate the JDK 'jar' tool robustly: a configured JAVA_HOME, then PATH, then the
# JDK backing the running 'java' (the last-resort probe must not let native stderr
# abort the build under $ErrorActionPreference = "Stop").
$jarTool = $null
if ($env:JAVA_HOME) {
    $candidate = Join-Path $env:JAVA_HOME "bin\jar.exe"
    if (Test-Path $candidate) { $jarTool = $candidate }
}
if (-not $jarTool) {
    $jarCommand = Get-Command jar -ErrorAction SilentlyContinue
    if ($null -ne $jarCommand) { $jarTool = $jarCommand.Source }
}
if (-not $jarTool) {
    $javaCommand = Get-Command java -ErrorAction SilentlyContinue
    if ($null -ne $javaCommand) {
        $candidate = Join-Path (Split-Path -Parent $javaCommand.Source) "jar.exe"
        if (Test-Path $candidate) {
            $jarTool = $candidate
        } else {
            $javaSettings = & {
                $ErrorActionPreference = "Continue"
                $PSNativeCommandUseErrorActionPreference = $false
                (& $javaCommand.Source -XshowSettings:properties -version 2>&1 | Out-String)
            }
            $javaHomeMatch = [regex]::Match($javaSettings, "java\.home\s*=\s*(.+)")
            if ($javaHomeMatch.Success) {
                $candidate = Join-Path $javaHomeMatch.Groups[1].Value.Trim() "bin\jar.exe"
                if (Test-Path $candidate) { $jarTool = $candidate }
            }
        }
    }
}
if (-not $jarTool) { throw "Could not locate the JDK 'jar' tool. Set JAVA_HOME to a JDK, or put 'jar' on PATH." }
& $jarTool cfm $jar $manifest -C $classes .
if ($LASTEXITCODE -ne 0) { throw "JAR packaging failed." }
$jarHash = (Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLowerInvariant()
Set-Content -LiteralPath (Join-Path $dist "MedicalSupply-RC.jar.sha256") -Value "$jarHash  MedicalSupply-RC.jar" -Encoding ascii
Copy-Item -LiteralPath (Join-Path $projectRoot "run-medical-supply.cmd") -Destination $dist
Copy-Item -LiteralPath $libRoot -Destination (Join-Path $dist "lib") -Recurse
foreach ($doc in @("README.md", "TESTING.md", "RELEASE_NOTES.md", "END-USER-GUIDE.html", "QUICK-REFERENCE.html", "SOP-TEMPLATE.html", "DATAVERSE-INVENTORY-SYNC.md", "INVENTORY-ANALYTICS-PLAN.md", "MACHINE-LEARNING-FORECASTING-PLAN.md", "THIRD-PARTY-NOTICES.md")) {
    $p = Join-Path $projectRoot $doc
    if (Test-Path $p) { Copy-Item -LiteralPath $p -Destination $dist }
}
$qual = Join-Path $projectRoot "qualification"
if (Test-Path $qual) { Copy-Item -LiteralPath $qual -Destination $dist -Recurse }
Write-Host "Built: $jar"
