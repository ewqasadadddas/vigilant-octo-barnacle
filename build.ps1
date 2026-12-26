# Compiles every plugin into jars\: build.ps1 [-Jdk <JDK home>] [-Libs <folders with Paper's libraries and the plugin jars>]
param([string]$Jdk = (Get-ChildItem "$PSScriptRoot\..\jdk" -Directory | Select-Object -First 1).FullName, [string[]]$Libs = @("$PSScriptRoot\..\final\libraries", "$PSScriptRoot\..\fresh"))
Set-Location $PSScriptRoot; if (Test-Path out) { Remove-Item out -Recurse -Force }; New-Item -ItemType Directory jars -Force | Out-Null
$deps = (Get-ChildItem $Libs -Recurse -Filter *.jar | ForEach-Object FullName) -join ';'
foreach ($m in 'core', 'teleport', 'regions', 'stash', 'cases', 'buyer', 'clans', 'events') {
  if (-not (Test-Path "$m\res\plugin.yml")) { continue }
  New-Item -ItemType Directory "out\$m" -Force | Out-Null; $name = (Select-String -Path "$m\res\plugin.yml" -Pattern '^name: (\S+)').Matches[0].Groups[1].Value
  $list = "out\$m.txt"; [IO.File]::WriteAllLines("$PSScriptRoot\$list", @('--release', '21', '-proc:none', '-nowarn', '-encoding', 'UTF-8', '-d', "out/$m", '-cp', ('"' + "$deps;out/core;out/stash".Replace('\', '/') + '"')) + @(Get-ChildItem "$m\src" -Recurse -Filter *.java | ForEach-Object { '"' + $_.FullName.Replace('\', '/') + '"' }))
  $ErrorActionPreference = 'Continue'; & "$Jdk\bin\javac.exe" "@$list" 2>&1 | Where-Object { "$_" -notmatch '^Note' } | ForEach-Object { "$_" }; if ($LASTEXITCODE) { "FAILED $name"; exit 1 }
  & "$Jdk\bin\jar.exe" --create --file "jars\$name.jar" -C "out\$m" . -C "$m\res" .; "$name.jar $((Get-Item "jars\$name.jar").Length)"
}
