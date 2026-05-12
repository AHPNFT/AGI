$files = @(
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_zh_hant.dart",
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_zh_hans.dart",
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_ja.dart",
    "e:\AGI\agi-src\flutter_app\lib\l10n\app_strings_en.dart"
)
foreach ($f in $files) {
    $content = [System.IO.File]::ReadAllText($f, [System.Text.Encoding]::UTF8)
    $newContent = $content
    $newContent = $newContent -replace 'AGI\.json', 'openclaw.json'
    $newContent = $newContent -replace 'AGI onboard', 'openclaw onboard'
    $newContent = $newContent -replace 'AGI configure', 'openclaw configure'
    $newContent = $newContent -replace 'AGI gateway', 'openclaw gateway'
    $newContent = $newContent -replace 'AGI channels', 'openclaw channels'
    $newContent = $newContent -replace '/root/\.AGI/', '/root/.openclaw/'
    $newContent = $newContent -replace 'AGI channels add', 'openclaw channels add'
    if ($newContent -ne $content) {
        [System.IO.File]::WriteAllText($f, $newContent, [System.Text.Encoding]::UTF8)
        Write-Host "Fixed: $f"
    }
}
Write-Host "Done fixing CLI command names in l10n files"
