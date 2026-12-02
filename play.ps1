# Starts a dev copy of Minecraft 26.3 with LinguaCraft, Jade, Mod Menu and Cloth Config.
# Run it from anywhere:  & "<path to this folder>\play.ps1"
$env:JAVA_HOME = "$env:USERPROFILE\.jdks\openjdk-25"
Set-Location $PSScriptRoot
.\gradlew.bat runClient -PwithJade -PwithSettings
