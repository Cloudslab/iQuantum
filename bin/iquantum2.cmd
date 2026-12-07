@echo off
rem iQuantum2 launcher for Windows.
rem
rem   bin\iquantum2 list [filter]                  list the examples
rem   bin\iquantum2 run <Example> [args...]        run one example
rem   bin\iquantum2 run-all [filter] [--timeout s] run many, each in its own JVM
rem   bin\iquantum2 gui                            open the desktop application
rem   bin\iquantum2 setup                          install the bundled QPUTwin (needs uv)
rem   bin\iquantum2 qputwin status^|start [twin...] the QPUTwin in use / keep one running
rem   bin\iquantum2 simulate <scenario.yaml> [--out DIR] [--no-pdf]  run a scenario file, write its PDF report
rem
rem Builds the runnable jar on first use (needs Maven). Extra JVM options: set JAVA_OPTS=-Xmx8g
rem QPUTwin comes with iQuantum2 (qputwin\, a git submodule) and starts by itself when needed.

setlocal
set "CALLER=%CD%"
set "ROOT=%~dp0.."
set "JAR=%ROOT%\modules\iquantum-examples\target\iquantum2-2.0.0.jar"

where java >nul 2>nul
if errorlevel 1 (
    echo Java was not found. Install JDK 21 or newer ^(see README: Installation^). 1>&2
    exit /b 1
)

if not exist "%JAR%" (
    rem Maven if it is installed, otherwise the Maven Wrapper (downloads Maven on first use)
    set "MVN=mvn"
    where mvn >nul 2>nul
    if errorlevel 1 set "MVN=%ROOT%\mvnw.cmd"
    echo Building iQuantum2 ^(first run only; setup.cmd does the full setup^)...
    if not exist "%ROOT%\qputwin\pyproject.toml" ( pushd "%ROOT%" & git submodule update --init qputwin & popd )
    pushd "%ROOT%"
    call "%%MVN%%" -q -B install -DskipTests
    if errorlevel 1 ( popd & exit /b 1 )
    popd
)

rem examples read dataset\ and write output\ relative to the repository root
pushd "%ROOT%"
java %JAVA_OPTS% "-Diquantum.cwd=%CALLER%" "-Diquantum.home=%ROOT%" -jar "%JAR%" %*
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%
