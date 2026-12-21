@echo off
setlocal
for %%I in ("%~dp0..") do set "root=%%~fI"
set "target=%root%\.codex\skills"
set "link=%root%\.agents\skills"
if not exist "%target%\" exit /b 1
if not exist "%root%\.agents\" mkdir "%root%\.agents" || exit /b 1
if exist "%link%" (
    powershell.exe -NoProfile -Command "$item = Get-Item -LiteralPath $env:link -Force; if ($item.LinkType -ne 'Junction' -or $item.Target -notcontains $env:target) { throw 'Check existing .agents/skills before linking' }"
    exit /b
)
mklink /J "%link%" "%target%"
