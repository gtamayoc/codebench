; La casilla de Tauri para eliminar los datos borra otras carpetas. Los de CodeBench quedan junto al .exe.
; Sin marcarla, desinstalar los conserva.
!macro NSIS_HOOK_POSTUNINSTALL
  ${If} $DeleteAppDataCheckboxState = 1
  ${AndIf} $UpdateMode <> 1
    RMDir /r "$INSTDIR\workspace"
    RMDir /r "$INSTDIR\logs"
    RMDir "$INSTDIR"
  ${EndIf}
!macroend
