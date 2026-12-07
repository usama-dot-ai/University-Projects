$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
New-Item -ItemType Directory -Force build | Out-Null
$sources = Get-ChildItem -Recurse -File -Filter *.java src/main/java
$arguments = $sources | ForEach-Object { '"' + $_.FullName.Replace('\', '/') + '"' }
[IO.File]::WriteAllLines("$PSScriptRoot/build/sources.txt", [string[]]$arguments)
javac --release 21 -encoding UTF-8 -cp 'lib/*' -d build '@build/sources.txt'
exit $LASTEXITCODE
