$libDir = "e:\AGI\agi-src\flutter_app\lib"
Get-ChildItem "$libDir\**\*.dart" -Recurse | ForEach-Object {
    $content = Get-Content $_.FullName -Raw -Encoding UTF8
    if ($content -match 'OpenClaw') {
        $newContent = $content -creplace "OpenClawApp", "AGIApp"
        $newContent = $newContent -creplace "OpenClaw AI Gateway", "AGI AI Gateway"
        $newContent = $newContent -creplace "Setup OpenClaw", "Setup AGI"
        $newContent = $newContent -creplace "Install OpenClaw", "Install AGI"
        $newContent = $newContent -creplace "Installing OpenClaw", "Installing AGI"
        $newContent = $newContent -creplace "OpenClaw installed", "AGI installed"
        $newContent = $newContent -creplace "OpenClaw version", "AGI version"
        $newContent = $newContent -creplace "OpenClaw Version", "AGI Version"
        $newContent = $newContent -creplace "OpenClaw release", "AGI release"
        $newContent = $newContent -creplace "OpenClaw Release", "AGI Release"
        $newContent = $newContent -creplace "OpenClaw onboarding", "AGI onboarding"
        $newContent = $newContent -creplace "OpenClaw Onboarding", "AGI Onboarding"
        $newContent = $newContent -creplace "OpenClaw configure", "AGI configure"
        $newContent = $newContent -creplace "OpenClaw Configure", "AGI Configure"
        $newContent = $newContent -creplace "OpenClaw installation", "AGI installation"
        $newContent = $newContent -creplace "OpenClaw Installation", "AGI Installation"
        $newContent = $newContent -creplace "OpenClaw settings", "AGI settings"
        $newContent = $newContent -creplace "OpenClaw Settings", "AGI Settings"
        $newContent = $newContent -creplace "OpenClaw core", "AGI core"
        $newContent = $newContent -creplace "OpenClaw ecosystem", "AGI ecosystem"
        $newContent = $newContent -creplace "OpenClaw dashboard", "AGI dashboard"
        $newContent = $newContent -creplace "OpenClaw Dashboard", "AGI Dashboard"
        $newContent = $newContent -creplace "OpenClaw channel", "AGI channel"
        $newContent = $newContent -creplace "OpenClaw CLI", "AGI CLI"
        $newContent = $newContent -creplace "OpenClaw Gateway", "AGI Gateway"
        $newContent = $newContent -creplace "OpenClaw updated", "AGI updated"
        $newContent = $newContent -creplace "OpenClaw switched", "AGI switched"
        $newContent = $newContent -creplace "OpenClaw setup", "AGI setup"
        $newContent = $newContent -creplace "'OpenClaw'", "'AGI'"
        $newContent = $newContent -creplace '"OpenClaw"', '"AGI"'
        $newContent = $newContent -creplace "OpenClaw v", "AGI v"
        if ($newContent -ne $content) {
            Set-Content -Path $_.FullName -Value $newContent -NoNewline -Encoding UTF8
            Write-Host "Updated: $($_.Name)"
        }
    }
}
Write-Host "Done replacing OpenClaw brand names in Dart files"
