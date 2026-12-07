<#
.SYNOPSIS
    Sets up iQuantum2 on Windows, from a fresh clone to a checked installation.

.DESCRIPTION
    1. Checks the prerequisites (JDK 21 or newer, Git, uv) and installs the missing ones with winget, after asking.
    2. Fetches the bundled QPUTwin (the qputwin\ git submodule).
    3. Builds iQuantum2 with the Maven Wrapper (no Maven installation needed).
    4. Installs QPUTwin's Python environment with uv.
    5. Checks the result: lists the examples, simulates a scenario and runs a circuit on a QPUTwin twin.

    Runs on Windows PowerShell 5.1 (part of Windows) and PowerShell 7. A log is written to output\setup.log.
    QPUTwin runs natively on Windows. If its installation fails, iQuantum2 still works without twins, and setup
    can be run again once the problem is fixed.

.PARAMETER Yes
    Install missing prerequisites without asking.

.PARAMETER WithTests
    Run the full test suite while building (several minutes).

.PARAMETER NoQPUTwin
    Skip QPUTwin.

.PARAMETER NoCheck
    Skip the final check.

.EXAMPLE
    .\setup.cmd
    .\setup.cmd -Yes
    powershell -ExecutionPolicy Bypass -File .\setup.ps1 -NoQPUTwin
#>
[Diagnostics.CodeAnalysis.SuppressMessageAttribute('PSAvoidUsingWriteHost', '',
    Justification = 'An interactive installer writes coloured progress to the console.')]
[Diagnostics.CodeAnalysis.SuppressMessageAttribute('PSReviewUnusedParameter', '',
    Justification = 'The switches are read by the functions below, in script scope.')]
[Diagnostics.CodeAnalysis.SuppressMessageAttribute('PSUseShouldProcessForStateChangingFunctions', '',
    Justification = 'These functions change only this script''s own process.')]
[CmdletBinding()]
param(
    [switch]$Yes,
    [switch]$WithTests,
    [switch]$NoQPUTwin,
    [switch]$NoCheck
)

Set-StrictMode -Version 3.0
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Output = Join-Path -Path $Root -ChildPath 'output'
$Log = Join-Path -Path $Output -ChildPath 'setup.log'
$MinJava = 21

# ------------------------------------------------------------------------------------------------- output
function Add-SetupLog {
    param([string]$Message)
    Add-Content -LiteralPath $Log -Value $Message -Encoding UTF8
}

function Write-Step {
    param([string]$Message)
    Write-Host ''
    Write-Host "==> $Message" -ForegroundColor White
    Add-SetupLog "==> $Message"
}

function Write-Info {
    param([string]$Message)
    Write-Host "    $Message"
    Add-SetupLog "    $Message"
}

function Write-Ok {
    param([string]$Message)
    Write-Host "    $Message" -ForegroundColor Green
    Add-SetupLog "    OK $Message"
}

function Write-Problem {
    param([string]$Message)
    Write-Host "    $Message" -ForegroundColor Yellow
    Add-SetupLog "    WARN $Message"
}

function Stop-Setup {
    param([string]$Message)
    Add-SetupLog "ERROR $Message"
    throw "Setup stopped: $Message (log: $Log)"
}

function Confirm-Install {
    param([string]$Question)
    if ($Yes) {
        return $true
    }
    $answer = Read-Host "    $Question [Y/n]"
    return ([string]::IsNullOrWhiteSpace($answer) -or $answer -match '^[Yy]')
}

# Runs a native command with its output sent to the log; returns whether it succeeded.
function Invoke-Native {
    param(
        [Parameter(Mandatory = $true)][string]$FilePath,
        [string[]]$Arguments = @(),
        [hashtable]$Environment = @{}
    )
    Add-SetupLog ('$ ' + $FilePath + ' ' + ($Arguments -join ' '))
    $saved = @{}
    foreach ($key in $Environment.Keys) {
        $saved[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
        [Environment]::SetEnvironmentVariable($key, $Environment[$key], 'Process')
    }
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $FilePath @Arguments *>&1 | ForEach-Object { Add-Content -LiteralPath $Log -Value "$_" -Encoding UTF8 }
        $code = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previous
        foreach ($key in $saved.Keys) {
            [Environment]::SetEnvironmentVariable($key, $saved[$key], 'Process')
        }
    }
    if ($code -ne 0) {
        Write-Problem "failed (exit code $code): $FilePath $($Arguments -join ' ')"
        Get-Content -LiteralPath $Log -Tail 20 | ForEach-Object { Write-Host "      $_" }
        return $false
    }
    return $true
}

# Reloads PATH from the registry, so tools installed by winget can be found in this session.
function Update-SessionPath {
    $machine = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $user = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = "$machine;$user"
}

function Test-Command {
    param([string]$Name)
    return [bool](Get-Command -Name $Name -ErrorAction SilentlyContinue)
}

function Install-WithWinget {
    param([string]$What, [string]$Id)
    if (-not (Test-Command 'winget')) {
        Write-Problem "winget is not available; install $What yourself (see the README)"
        return $false
    }
    if (-not (Confirm-Install "Install $What (winget install $Id)?")) {
        return $false
    }
    Write-Info "Installing $What with winget"
    $done = Invoke-Native -FilePath 'winget' -Arguments @('install', '--id', $Id, '--exact', '--silent',
        '--accept-source-agreements', '--accept-package-agreements')
    Update-SessionPath
    return $done
}

# ------------------------------------------------------------------------------------------------- prerequisites
function Get-JavacMajor {
    param([string]$Javac)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $text = (& $Javac -version 2>&1 | Out-String)
    }
    catch {
        return 0
    }
    finally {
        $ErrorActionPreference = $previous
    }
    if ($text -match 'javac\s+(\d+)(\.(\d+))?') {
        if ($Matches[1] -eq '1') {
            return [int]$Matches[3]
        }
        return [int]$Matches[1]
    }
    return 0
}

function Find-Jdk {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:JAVA_HOME) {
        $candidates.Add((Join-Path -Path $env:JAVA_HOME -ChildPath 'bin\javac.exe'))
    }
    $onPath = Get-Command -Name 'javac' -ErrorAction SilentlyContinue
    if ($onPath) {
        $candidates.Add($onPath.Source)
    }
    foreach ($base in @("$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java", "$env:ProgramFiles\Microsoft",
            "$env:ProgramFiles\Zulu", "$env:ProgramFiles\Amazon Corretto")) {
        if (Test-Path -LiteralPath $base) {
            Get-ChildItem -LiteralPath $base -Directory -ErrorAction SilentlyContinue |
                Sort-Object -Property Name -Descending |
                ForEach-Object { $candidates.Add((Join-Path -Path $_.FullName -ChildPath 'bin\javac.exe')) }
        }
    }
    foreach ($javac in $candidates) {
        if (-not (Test-Path -LiteralPath $javac)) {
            continue
        }
        $major = Get-JavacMajor -Javac $javac
        if ($major -ge $MinJava) {
            $jdkHome = Split-Path -Parent (Split-Path -Parent $javac)
            $env:JAVA_HOME = $jdkHome
            $env:Path = (Join-Path -Path $jdkHome -ChildPath 'bin') + ';' + $env:Path
            Write-Ok "JDK ${major}: $jdkHome"
            return $true
        }
    }
    return $false
}

function Confirm-Jdk {
    if (Find-Jdk) {
        return
    }
    Write-Problem "no JDK $MinJava or newer found (a JRE without javac is not enough)"
    [void](Install-WithWinget -What "a JDK $MinJava (Eclipse Temurin)" -Id 'EclipseAdoptium.Temurin.21.JDK')
    if (-not (Find-Jdk)) {
        Stop-Setup "install a JDK $MinJava or newer (https://adoptium.net/temurin/releases/?version=21) and run setup again"
    }
}

function Confirm-Git {
    if (-not (Test-Command 'git')) {
        [void](Install-WithWinget -What 'Git' -Id 'Git.Git')
    }
    if (-not (Test-Command 'git')) {
        Stop-Setup 'Git is missing; install it from https://git-scm.com and run setup again'
    }
    Write-Ok "Git: $((Get-Command -Name 'git').Source)"
}

function Find-Uv {
    $onPath = Get-Command -Name 'uv' -ErrorAction SilentlyContinue
    if ($onPath) {
        return $onPath.Source
    }
    foreach ($candidate in @((Join-Path -Path $env:USERPROFILE -ChildPath '.local\bin\uv.exe'),
            (Join-Path -Path $env:USERPROFILE -ChildPath '.cargo\bin\uv.exe'))) {
        if (Test-Path -LiteralPath $candidate) {
            $env:Path = (Split-Path -Parent $candidate) + ';' + $env:Path
            return $candidate
        }
    }
    return $null
}

function Confirm-Uv {
    $uv = Find-Uv
    if (-not $uv) {
        if (-not (Install-WithWinget -What 'uv' -Id 'astral-sh.uv')) {
            if (Confirm-Install 'Install uv with its official installer (https://astral.sh/uv/install.ps1)?') {
                $installer = Join-Path -Path ([IO.Path]::GetTempPath()) -ChildPath 'uv-install.ps1'
                Invoke-WebRequest -Uri 'https://astral.sh/uv/install.ps1' -OutFile $installer -UseBasicParsing
                [void](Invoke-Native -FilePath 'powershell' -Arguments @('-NoProfile', '-ExecutionPolicy', 'Bypass',
                        '-File', $installer))
                Remove-Item -LiteralPath $installer -ErrorAction SilentlyContinue
                Update-SessionPath
            }
        }
        $uv = Find-Uv
    }
    if (-not $uv) {
        Stop-Setup 'uv is missing; install it (https://docs.astral.sh/uv/) or run setup with -NoQPUTwin'
    }
    Write-Ok "uv: $uv"
}

# ------------------------------------------------------------------------------------------------- iQuantum2
function Get-QPUTwinSource {
    Write-Step 'QPUTwin source'
    if (Test-Path -LiteralPath (Join-Path -Path $Root -ChildPath 'qputwin\pyproject.toml')) {
        Write-Ok 'qputwin\ is present'
    }
    elseif (Test-Path -LiteralPath (Join-Path -Path $Root -ChildPath '.git')) {
        Write-Info 'Fetching the qputwin submodule'
        if (-not (Invoke-Native -FilePath 'git' -Arguments @('-C', $Root, 'submodule', 'update', '--init', 'qputwin'))) {
            Stop-Setup 'git could not fetch the qputwin submodule'
        }
        Write-Ok 'qputwin\ fetched'
    }
    else {
        Write-Info 'Not a git checkout: cloning QPUTwin into qputwin\'
        $target = Join-Path -Path $Root -ChildPath 'qputwin'
        if (-not (Invoke-Native -FilePath 'git' -Arguments @('clone', '--depth', '1',
                    'https://github.com/Cloudslab/QPUTwin.git', $target))) {
            Stop-Setup 'git could not clone QPUTwin'
        }
        Write-Ok 'qputwin\ cloned'
    }
}

function Invoke-Build {
    Write-Step 'Building iQuantum2 (Maven Wrapper)'
    $arguments = @('-B', '-q', 'install')
    if ($WithTests) {
        Write-Info 'with every test: several minutes'
    }
    else {
        $arguments += '-DskipTests'
        Write-Info 'about a minute; the first build also downloads Maven and the dependencies'
    }
    Push-Location -LiteralPath $Root
    try {
        $built = Invoke-Native -FilePath (Join-Path -Path $Root -ChildPath 'mvnw.cmd') -Arguments $arguments
    }
    finally {
        Pop-Location
    }
    if (-not $built) {
        Stop-Setup 'the build failed'
    }
    Write-Ok 'built modules\iquantum-examples\target\iquantum2-2.0.0.jar'
}

function Invoke-Launcher {
    param([string[]]$Arguments, [hashtable]$Environment = @{})
    Push-Location -LiteralPath $Root
    try {
        return Invoke-Native -FilePath (Join-Path -Path $Root -ChildPath 'bin\iquantum2.cmd') -Arguments $Arguments `
            -Environment $Environment
    }
    finally {
        Pop-Location
    }
}

function Install-QPUTwin {
    Write-Step "QPUTwin's Python environment (uv)"
    if (Invoke-Launcher -Arguments @('setup')) {
        Write-Ok 'QPUTwin is installed; it starts by itself when a run needs it'
        return $true
    }
    Write-Problem ('QPUTwin could not be installed; see output\setup.log. iQuantum2 works without twins; run ' +
        'setup.cmd again once the problem is fixed, or set QPUTWIN_URL to a QPUTwin that is already running.')
    return $false
}

function Test-Installation {
    param([bool]$WithTwins)
    Write-Step 'Checking the installation'
    if (-not (Invoke-Launcher -Arguments @('list'))) {
        Stop-Setup 'the launcher does not start'
    }
    Write-Ok 'the launcher lists the examples'
    $out = Join-Path -Path $Output -ChildPath 'setup-check'
    if (-not (Invoke-Launcher -Arguments @('simulate', 'scenarios\hybrid-pipeline.yaml', '--out', $out))) {
        Stop-Setup 'simulating scenarios\hybrid-pipeline.yaml failed'
    }
    if (-not (Test-Path -LiteralPath (Join-Path -Path $out -ChildPath 'report.pdf'))) {
        Stop-Setup 'the check scenario wrote no report.pdf'
    }
    Write-Ok 'a scenario runs and writes its report: output\setup-check\report.pdf'
    if ($WithTwins) {
        Write-Info 'running a GHZ circuit on the ionq_forte twin (starts QPUTwin for a few seconds)'
        $ran = Invoke-Launcher -Arguments @('run', 'QPUTwinExample1') -Environment @{ QPUTWIN_TWINS = 'ionq_forte' }
        if ($ran -and (Select-String -LiteralPath $Log -Pattern 'All QTasks succeeded: true' -SimpleMatch -Quiet)) {
            Write-Ok 'QPUTwin starts and runs circuits on its twins'
        }
        else {
            Write-Problem 'QPUTwin did not run the circuit; see the logs in output\qputwin\'
        }
    }
}

function Write-Summary {
    Write-Host ''
    Write-Host 'iQuantum2 is ready.' -ForegroundColor Green
    Write-Host ''
    Write-Host "  cd `"$Root`""
    Write-Host '  bin\iquantum2 gui                                    # iQuantum2 Studio, the desktop application'
    Write-Host '  bin\iquantum2 simulate scenarios\full-stack.yaml     # a scenario with everything, as a PDF report'
    Write-Host '  bin\iquantum2 list                                   # every example'
    Write-Host ''
    $javaOnPath = Get-Command -Name 'java' -ErrorAction SilentlyContinue
    if (-not $javaOnPath -or -not $javaOnPath.Source.StartsWith($env:JAVA_HOME)) {
        Write-Host 'The JDK used here is not the first on your PATH. To make it permanent, run:'
        Write-Host "  setx JAVA_HOME `"$env:JAVA_HOME`""
    }
}

# ------------------------------------------------------------------------------------------------- main
New-Item -ItemType Directory -Path $Output -Force | Out-Null
Set-Content -LiteralPath $Log -Value "iQuantum2 setup $(Get-Date -Format s)" -Encoding UTF8
Write-Host "iQuantum2 setup  (log: $Log)" -ForegroundColor White
try {
    Write-Info "System: $([Environment]::OSVersion.VersionString), PowerShell $($PSVersionTable.PSVersion)"
    Write-Step 'Prerequisites'
    Confirm-Git
    Confirm-Jdk
    if (-not $NoQPUTwin) {
        Confirm-Uv
        Get-QPUTwinSource
    }
    Invoke-Build
    $twins = $false
    if (-not $NoQPUTwin) {
        $twins = Install-QPUTwin
    }
    if (-not $NoCheck) {
        Test-Installation -WithTwins $twins
    }
    Write-Summary
}
catch {
    Write-Host ''
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
}
