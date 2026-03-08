@REM Maven Wrapper for Windows
@REM ----------------------------------------------------------------------------
@REM Licensed to the Apache Software Foundation (ASF) under one
@REM or more contributor license agreements.
@REM ----------------------------------------------------------------------------

@IF "%__MVNW_ARG0_NAME__%"=="" (SET __MVNW_ARG0_NAME__=%~nx0)
@SET %%x=

SET MAVEN_PROJECTBASEDIR=%~dp0
IF NOT "%MAVEN_PROJECTBASEDIR:~-1%"=="\" (SET MAVEN_PROJECTBASEDIR=%MAVEN_PROJECTBASEDIR%\)

@SET WRAPPER_JAR="%MAVEN_PROJECTBASEDIR%.mvn\wrapper\maven-wrapper.jar"
@SET WRAPPER_LAUNCHER=org.apache.maven.wrapper.MavenWrapperMain

@IF NOT EXIST %WRAPPER_JAR% (
  @SET DOWNLOAD_URL=
  FOR /F "tokens=2 delims==" %%a IN ('%SystemRoot%\System32\findstr /i "wrapperUrl" "%MAVEN_PROJECTBASEDIR%.mvn\wrapper\maven-wrapper.properties"') DO @SET DOWNLOAD_URL=%%a
  @ECHO Downloading Maven Wrapper from: %DOWNLOAD_URL%
  powershell -Command "(New-Object Net.WebClient).DownloadFile('%DOWNLOAD_URL%', %WRAPPER_JAR%)"
)

@"%JAVA_HOME%\bin\java.exe" ^
  -classpath %WRAPPER_JAR% ^
  "-Dmaven.multiModuleProjectDirectory=%MAVEN_PROJECTBASEDIR%" ^
  %WRAPPER_LAUNCHER% %MAVEN_CONFIG% %*
