$langDir = "e:\AGI\agi-src\flutter_app\lib\l10n"
Get-ChildItem "$langDir\*.dart" | ForEach-Object {
    $content = Get-Content $_.FullName -Raw -Encoding UTF8
    $newContent = $content -replace "'appName': 'OpenClaw'", "'appName': 'AGI'"
    Set-Content -Path $_.FullName -Value $newContent -NoNewline -Encoding UTF8
}
Write-Host "Done replacing appName in l10n files"
