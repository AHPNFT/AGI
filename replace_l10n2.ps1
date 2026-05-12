$files = @(
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_zh_hant.dart",
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_zh_hans.dart",
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_ja.dart",
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_en.dart"
)
foreach ($f in $files) {
    $content = [System.IO.File]::ReadAllText($f, [System.Text.Encoding]::UTF8)
    $newContent = $content -replace 'OpenClaw', 'AGI'
    if ($newContent -ne $content) {
        [System.IO.File]::WriteAllText($f, $newContent, [System.Text.Encoding]::UTF8)
        Write-Host "Updated: $f"
    }
}
Write-Host "Done"
