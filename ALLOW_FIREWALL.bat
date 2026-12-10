@echo off
chcp 65001 >nul
REM SatLink Remote PRO - open Windows Firewall ports for the phone
REM 7777  = SatLinkRelayServer (Relay)
REM 47655 = SatLinkRemotePRO (direct Wi-Fi connection)

net session >nul 2>&1
if %errorlevel% neq 0 (
    echo Requesting administrator permission...
    powershell -NoProfile -Command "Start-Process -FilePath '%~f0' -Verb RunAs"
    exit /b
)

netsh advfirewall firewall delete rule name="SatLink Relay 7777" >nul 2>&1
netsh advfirewall firewall delete rule name="SatLink Agent 47655" >nul 2>&1
netsh advfirewall firewall add rule name="SatLink Relay 7777" dir=in action=allow protocol=TCP localport=7777 profile=any
netsh advfirewall firewall add rule name="SatLink Agent 47655" dir=in action=allow protocol=TCP localport=47655 profile=any

echo.
echo Done: ports 7777 and 47655 are open in Windows Firewall.
echo تم فتح المنافذ 7777 و 47655 بجدار الحماية.
echo.
pause
