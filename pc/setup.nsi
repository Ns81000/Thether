Unicode true
RequestExecutionLevel admin
!include "MUI2.nsh"
!define MUI_ICON "Tether.ico"
!define MUI_UNICON "Tether.ico"
!include "x64.nsh"
!include "LogicLib.nsh"
!ifndef BINARY
!define BINARY "target\release\tether.exe"
!endif
!define Key "Software\Microsoft\Windows\CurrentVersion\Uninstall\TetherPC"
Name "Tether"
OutFile "Tether-Setup.exe"
InstallDir "$PROGRAMFILES64\Tether"
SetCompressor /SOLID lzma
ShowInstDetails show
VIProductVersion 4.0.1.0
VIAddVersionKey "ProductName" "Tether"
VIAddVersionKey "FileDescription" "Tether for Windows 11"
VIAddVersionKey "FileVersion" "4.0.1"
VIAddVersionKey "LegalCopyright" "Tether"
!define MUI_WELCOMEFINISHPAGE_BITMAP "welcome.bmp"
!define MUI_WELCOMEPAGE_TITLE "Connect your PC to Tether"
!define MUI_WELCOMEPAGE_TEXT "Install an automatic Windows service for power and status, plus a hidden session helper for Lock and optional photos.$\r$\n$\r$\nInstall as the PC owner. Have a Cloudflare Free account with workers.dev enabled and a temporary Workers Scripts Edit token ready. Upgrades preserve pairing."
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_REBOOTLATER_DEFAULT
!define MUI_FINISHPAGE_TEXT_REBOOT "Restart Windows to finish setting up Lock and Camera. Save your work and revoke any temporary token first. After restart, open Tether from Start."
!define MUI_FINISHPAGE_TEXT_REBOOTNOW "Restart now when I click Finish"
!define MUI_FINISHPAGE_TEXT_REBOOTLATER "I will restart later"
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"
Var upgrade

Function .onInit
 SetRegView 64
 StrCpy $INSTDIR "$PROGRAMFILES64\Tether"
 ReadRegStr $0 HKLM "SOFTWARE\Microsoft\Windows NT\CurrentVersion" "CurrentBuildNumber"
 ${If} $0 < 22000
 SetErrorLevel 10
 MessageBox MB_ICONSTOP "Windows 11 x64 required."
 Abort
 ${EndIf}
FunctionEnd

!macro stop
 nsExec::Exec '"$SYSDIR\sc.exe" stop TetherPC'
 Pop $0
 Sleep 1400
!macroend

Section "Tether"
 SetShellVarContext all
 StrCpy $upgrade 0
 ReadRegStr $0 HKLM "${Key}" "InstallLocation"
 ${If} $0 == "$INSTDIR"
 IfFileExists "$INSTDIR\private\owner.json" 0 conflict
 StrCpy $upgrade 1
 !insertmacro stop
 Delete "$INSTDIR\previous.exe"
 ClearErrors
 Rename "$INSTDIR\Tether.exe" "$INSTDIR\previous.exe"
 IfErrors 0 +4
 nsExec::Exec '"$SYSDIR\sc.exe" start TetherPC'
 Pop $0
 Goto conflict
 ${Else}
 IfFileExists "$INSTDIR\*.*" conflict
 nsExec::Exec '"$SYSDIR\sc.exe" query TetherPC'
 Pop $0
 StrCmp $0 1060 +2
 Goto conflict
 ${EndIf}
 SetErrorLevel 12
 SetOutPath "$INSTDIR"
 SetOverwrite on
 ClearErrors
 File "/oname=Tether.exe" "${BINARY}"
 IfErrors rollback
 ${If} $upgrade == 0
 CreateDirectory "$INSTDIR\private"
 SetErrorLevel 13
 nsExec::Exec '"$SYSDIR\icacls.exe" "$INSTDIR\private" /inheritance:r /grant:r "*S-1-5-18:(OI)(CI)F" "*S-1-5-32-544:(OI)(CI)F"'
 Pop $0
 StrCmp $0 0 +2
 Goto rollback
 SetErrorLevel 14
 nsExec::Exec '"$SYSDIR\sc.exe" create TetherPC binPath= "\"$INSTDIR\Tether.exe\" service" start= auto DisplayName= "Tether PC Remote"'
 Pop $0
 StrCmp $0 0 +2
 Goto rollback
 SetErrorLevel 15
 nsExec::Exec '"$SYSDIR\sc.exe" privs TetherPC SeChangeNotifyPrivilege/SeShutdownPrivilege'
 Pop $0
 StrCmp $0 0 +2
 Goto cleanup
 SetErrorLevel 16
 nsExec::Exec '"$SYSDIR\sc.exe" failure TetherPC reset= 86400 actions= restart/5000/restart/15000/restart/60000'
 Pop $0
 StrCmp $0 0 +2
 Goto cleanup
 ${EndIf}
 SetErrorLevel 17
 nsExec::Exec '"$SYSDIR\sc.exe" start TetherPC'
 Pop $0
 StrCmp $0 0 +2
 Goto cleanup
 ${If} $upgrade == 0
 SetErrorLevel 18
 ExecWait '"$INSTDIR\Tether.exe" setup' $0
 StrCmp $0 0 +2
 Goto cleanup
 ${EndIf}
 WriteUninstaller "$INSTDIR\Uninstall.exe"
 WriteRegStr HKLM "${Key}" "DisplayName" "Tether"
 WriteRegStr HKLM "${Key}" "DisplayVersion" "4.0.1"
 WriteRegStr HKLM "${Key}" "InstallLocation" "$INSTDIR"
 WriteRegStr HKLM "${Key}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
 WriteRegStr HKLM "Software\Microsoft\Windows\CurrentVersion\Run" "TetherPC" '"$INSTDIR\Tether.exe" session'
 CreateShortCut "$SMPROGRAMS\Tether.lnk" "$INSTDIR\Tether.exe" "manage"
 ; Discard the retired 4.0.0 sign-in journal only after a successful upgrade.
 Delete /REBOOTOK "$INSTDIR\private\failed-login"
 Delete /REBOOTOK "$INSTDIR\previous.exe"
 Goto done
 cleanup:
 !insertmacro stop
 ${If} $upgrade == 0
 nsExec::Exec '"$SYSDIR\sc.exe" delete TetherPC'
 Pop $0
 ${EndIf}
 rollback:
 SetOutPath "$TEMP"
 Delete "$INSTDIR\Tether.exe"
 ${If} $upgrade == 1
 Rename "$INSTDIR\previous.exe" "$INSTDIR\Tether.exe"
 nsExec::Exec '"$SYSDIR\sc.exe" start TetherPC'
 Pop $0
 ${Else}
 RMDir "$INSTDIR\private"
 RMDir "$INSTDIR"
 ${EndIf}
 MessageBox MB_ICONSTOP "Installation cancelled or failed. Revoke any temporary token."
 Abort
 conflict:
 SetErrorLevel 11
 MessageBox MB_ICONSTOP "Existing files or service conflict. Close Tether or restart Windows before retrying."
 Abort
 done:
 IfSilent +2
 SetRebootFlag true
 SetErrorLevel 0
SectionEnd

Section "Uninstall"
 SetOutPath "$TEMP"
 SetRegView 64
 SetShellVarContext all
 ReadRegStr $0 HKLM "${Key}" "InstallLocation"
 StrCmp $0 "$INSTDIR" +2
 Abort
 MessageBox MB_YESNO|MB_DEFBUTTON2 "Remove Tether and its pairing from this PC? The cloud relay will remain. To remove it first, cancel and use Delete relay in Tether." IDYES +2
 Abort
 !insertmacro stop
 nsExec::Exec '"$SYSDIR\sc.exe" delete TetherPC'
 Pop $0
 DeleteRegValue HKLM "Software\Microsoft\Windows\CurrentVersion\Run" "TetherPC"
 DeleteRegKey HKLM "${Key}"
 Delete "$SMPROGRAMS\Tether.lnk"
 Delete "$INSTDIR\private\owner.json"
 Delete "$INSTDIR\private\verify"
 Delete "$INSTDIR\private\confirm"
 Delete "$INSTDIR\private\contact"
 Delete "$INSTDIR\private\phone"
 Delete "$INSTDIR\private\mutex"
 Delete "$INSTDIR\private\failed-login"
 RMDir "$INSTDIR\private"
 Delete /REBOOTOK "$INSTDIR\Tether.exe"
 Delete /REBOOTOK "$INSTDIR\previous.exe"
 Delete "$INSTDIR\Uninstall.exe"
 RMDir /REBOOTOK "$INSTDIR"
SectionEnd
