@echo off
rem The Interview Lab command line (Windows). Builds the CLI on first use, then runs it.
rem Needs JDK 25 (set JAVA_HOME or have java on the PATH). NOT YET VERIFIED ON WINDOWS: see docs/planning/KNOWN_LIMITATIONS.md.
setlocal
set "ROOT=%~dp0"
set "JAR=%ROOT%cli\lab-cli\target\lab-cli-0.1.0-SNAPSHOT.jar"
set "CPFILE=%ROOT%cli\lab-cli\target\classpath.txt"
if defined JAVA_HOME (set "JAVA=%JAVA_HOME%\bin\java") else (set "JAVA=java")
if not exist "%JAR%" goto build
if not exist "%CPFILE%" goto build
goto run
:build
echo building the lab command line (first use)... 1>&2
call "%ROOT%mvnw.cmd" -q -B -f "%ROOT%pom.xml" -pl cli/lab-cli -am package -DskipTests %LAB_MAVEN_ARGS% 1>&2
if errorlevel 1 exit /b 4
:run
set /p CP=<"%CPFILE%"
"%JAVA%" -Dlab.repo="%ROOT%." -cp "%JAR%;%CP%" com.interviewlab.lab.cli.Lab %*
exit /b %ERRORLEVEL%
