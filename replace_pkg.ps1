$dir = "e:\AGI\agi-src\flutter_app\android\app\src\main\kotlin\com\nxg\openclawproot"
Get-ChildItem "$dir\*.kt" | ForEach-Object {
    $content = Get-Content $_.FullName -Raw
    $newContent = $content -replace 'com\.junwan666\.openclawzh', 'ai.agi.app'
    Set-Content -Path $_.FullName -Value $newContent -NoNewline
}
Write-Host "Done replacing package names in Kotlin files"
