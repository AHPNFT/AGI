$JNILIBS_DIR = "e:\AGI\agi-src\flutter_app\android\src\main\jniLibs"
$JNILIBS_DIR = "e:\AGI\agi-src\flutter_app\android\app\src\main\jniLibs"
$TERMUX_REPO = "https://packages.termux.dev/apt/termux-main"

function Fetch-TermuxPkg {
    param([string]$PkgName, [string]$DebArch, [string]$ExtractDir)

    Write-Host "  Fetching $PkgName for $DebArch..."
    $packagesUrl = "$TERMUX_REPO/dists/stable/main/binary-$DebArch/Packages"
    $packages = Invoke-WebRequest -Uri $packagesUrl -UseBasicParsing | Select-Object -ExpandProperty Content
    $lines = $packages -split "`n"
    $inPkg = $false
    $filename = $null
    foreach ($line in $lines) {
        if ($line -match "^Package: $PkgName`$") { $inPkg = $true; continue }
        if ($inPkg -and $line -match "^Filename: (.+)") { $filename = $Matches[1]; break }
        if ($inPkg -and $line -match "^Package:" -and $line -notmatch $PkgName) { $inPkg = $false }
    }
    if (-not $filename) {
        Write-Host "  WARN: $PkgName not found for $DebArch"
        return $false
    }
    $debUrl = "$TERMUX_REPO/$filename"
    $debFile = "$ExtractDir/$PkgName-$DebArch.deb"
    New-Item -ItemType Directory -Path $ExtractDir -Force | Out-Null
    Write-Host "  Downloading $debUrl..."
    Invoke-WebRequest -Uri $debUrl -OutFile $debFile -UseBasicParsing
    Write-Host "  Downloaded $PkgName ($((Get-Item $debFile).Length / 1KB) KB)"
    return $debFile
}

$abis = @(
    @{ jni="arm64-v8a"; deb="aarch64" },
    @{ jni="armeabi-v7a"; deb="arm" },
    @{ jni="x86_64"; deb="x86_64" }
)

foreach ($abi in $abis) {
    $jniAbi = $abi.jni
    $debArch = $abi.deb
    $outDir = "$JNILIBS_DIR/$jniAbi"
    New-Item -ItemType Directory -Path $outDir -Force | Out-Null

    Write-Host "`n[$jniAbi] Processing..."

    $tmpDir = "$env:TEMP\proot-$jniAbi"
    New-Item -ItemType Directory -Path $tmpDir -Force | Out-Null

    $prootDeb = Fetch-TermuxPkg "proot" $debArch $tmpDir
    $tallocDeb = Fetch-TermuxPkg "libtalloc" $debArch $tmpDir

    if (-not $prootDeb) {
        Write-Host "  [$jniAbi] FAILED - proot not found"
        continue
    }

    Write-Host "  Extracting proot..."
    $prootExtractDir = "$tmpDir\proot_extract"
    New-Item -ItemType Directory -Path $prootExtractDir -Force | Out-Null
    Push-Location $prootExtractDir
    try {
        & 7z x $prootDeb -y 2>$null | Out-Null
        $dataTar = Get-ChildItem -Filter "data.tar.*" | Select-Object -First 1
        if ($dataTar) {
            & 7z x $dataTar.FullName -y 2>$null | Out-Null
        }
    } finally {
        Pop-Location
    }

    $prootBin = Get-ChildItem -Path $prootExtractDir -Recurse -Filter "proot" | Where-Object { $_.DirectoryName -match "bin" } | Select-Object -First 1
    if ($prootBin) {
        Copy-Item $prootBin.FullName "$outDir/libproot.so" -Force
        Write-Host "  Copied proot -> libproot.so"
    } else {
        Write-Host "  WARN: proot binary not found in deb"
    }

    $loader = Get-ChildItem -Path $prootExtractDir -Recurse -Filter "loader" | Where-Object { $_.DirectoryName -match "proot" -and $_.Name -notmatch "32" } | Select-Object -First 1
    if ($loader) {
        Copy-Item $loader.FullName "$outDir/libprootloader.so" -Force
        Write-Host "  Copied loader -> libprootloader.so"
    }

    if ($tallocDeb) {
        Write-Host "  Extracting libtalloc..."
        $tallocExtractDir = "$tmpDir\talloc_extract"
        New-Item -ItemType Directory -Path $tallocExtractDir -Force | Out-Null
        Push-Location $tallocExtractDir
        try {
            & 7z x $tallocDeb -y 2>$null | Out-Null
            $dataTar = Get-ChildItem -Filter "data.tar.*" | Select-Object -First 1
            if ($dataTar) {
                & 7z x $dataTar.FullName -y 2>$null | Out-Null
            }
        } finally {
            Pop-Location
        }

        $tallocLib = Get-ChildItem -Path $tallocExtractDir -Recurse -Filter "libtalloc.so.*" | Select-Object -First 1
        if (-not $tallocLib) {
            $tallocLib = Get-ChildItem -Path $tallocExtractDir -Recurse -Filter "libtalloc.so" | Select-Object -First 1
        }
        if ($tallocLib) {
            Copy-Item $tallocLib.FullName "$outDir/libtalloc.so" -Force
            Write-Host "  Copied libtalloc -> libtalloc.so"
        } else {
            Write-Host "  WARN: libtalloc not found in deb"
        }
    }

    Write-Host "  [$jniAbi] Done: $(Get-ChildItem $outDir | ForEach-Object { $_.Name })"
}

Write-Host "`n=== Summary ==="
Get-ChildItem -Path $JNILIBS_DIR -Recurse -Filter "*.so" | ForEach-Object {
    Write-Host "  $($_.FullName) - $([math]::Round($_.Length / 1KB)) KB"
}
