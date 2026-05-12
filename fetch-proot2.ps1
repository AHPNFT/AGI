$JNILIBS_DIR = "e:\AGI\agi-src\flutter_app\android\app\src\main\jniLibs"
$TERMUX_REPO = "https://packages.termux.dev/apt/termux-main"
$TMP_DIR = "$env:TEMP\proot-fetch"

function Get-TermuxDebUrl {
    param([string]$PkgName, [string]$DebArch)
    $packagesUrl = "$TERMUX_REPO/dists/stable/main/binary-$DebArch/Packages"
    Write-Host "  Fetching package index for $DebArch..."
    $packages = (Invoke-WebRequest -Uri $packagesUrl -UseBasicParsing).Content
    $lines = $packages -split "`n"
    $inPkg = $false
    $filename = $null
    foreach ($line in $lines) {
        $trimmed = $line.Trim()
        if ($trimmed -eq "Package: $PkgName") { $inPkg = $true; continue }
        if ($inPkg -and $trimmed -match "^Filename:\s*(.+)") { $filename = $Matches[1].Trim(); break }
        if ($inPkg -and $trimmed -match "^Package:" -and $trimmed -ne "Package: $PkgName") { $inPkg = $false }
    }
    if ($filename) { return "$TERMUX_REPO/$filename" }
    return $null
}

function Extract-Deb {
    param([string]$DebPath, [string]$OutputDir)
    New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
    $arBytes = [System.IO.File]::ReadAllBytes($DebPath)
    $arText = [System.Text.Encoding]::ASCII.GetString($arBytes)

    $dataTarOffset = $null
    $dataTarName = $null
    $pattern = "data\.tar\.(xz|gz|zst)"
    $match = [regex]::Match($arText, $pattern)
    if ($match.Success) {
        $dataTarName = $match.Value
        $headerIdx = $arText.IndexOf($dataTarName)
        $entryStart = $arText.LastIndexOf("!<arch>`n", $headerIdx)
        if ($entryStart -ge 0) {
            $entryHeader = $arText.Substring($entryStart, 60)
            $sizeStr = $entryHeader.Substring(48, 10).Trim()
            $size = [long]$sizeStr
            $nameEnd = $arText.IndexOf("`n", $entryStart + 8)
            $dataStart = $entryStart + 60
            if ($dataStart % 2 -eq 1) { $dataStart++ }
            [System.IO.File]::WriteAllBytes("$OutputDir/$dataTarName", $arBytes[$dataStart..($dataStart + $size - 1)])
            Write-Host "  Extracted $dataTarName ($([math]::Round($size / 1KB)) KB)"
            return "$OutputDir/$dataTarName"
        }
    }
    Write-Host "  ERROR: Could not find data.tar in deb"
    return $null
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
    $abiTmp = "$TMP_DIR/$jniAbi"
    New-Item -ItemType Directory -Path $abiTmp -Force | Out-Null

    Write-Host "`n=== [$jniAbi] ==="

    $prootUrl = Get-TermuxDebUrl "proot" $debArch
    $tallocUrl = Get-TermuxDebUrl "libtalloc" $debArch

    if (-not $prootUrl) { Write-Host "  SKIP: proot not found"; continue }

    Write-Host "  Downloading proot..."
    $prootDeb = "$abiTmp/proot.deb"
    Invoke-WebRequest -Uri $prootUrl -OutFile $prootDeb -UseBasicParsing

    Write-Host "  Downloading libtalloc..."
    $tallocDeb = "$abiTmp/libtalloc.deb"
    if ($tallocUrl) {
        Invoke-WebRequest -Uri $tallocUrl -OutFile $tallocDeb -UseBasicParsing
    }

    Write-Host "  Extracting proot deb..."
    $prootExtractDir = "$abiTmp/proot_out"
    $dataTar = Extract-Deb $prootDeb $prootExtractDir
    if ($dataTar) {
        $tarExtractDir = "$abiTmp/proot_tar"
        New-Item -ItemType Directory -Path $tarExtractDir -Force | Out-Null
        if ($dataTar -match "\.xz$") {
            Write-Host "  Decompressing xz..."
            try {
                & xz -d -k $dataTar 2>$null
                $tarFile = $dataTar -replace '\.xz$', ''
            } catch {
                Write-Host "  xz not available, trying alternative..."
                $tarFile = $null
            }
        } elseif ($dataTar -match "\.gz$") {
            $tarFile = $dataTar
        } else {
            $tarFile = $dataTar
        }

        if ($tarFile -and (Test-Path $tarFile)) {
            Write-Host "  Extracting tar..."
            try {
                Add-Type -AssemblyName System.IO.Compression.FileSystem
                $stream = [System.IO.File]::OpenRead($tarFile)
                $reader = New-Object System.IO.Compression.GZipStream($stream, [System.IO.Compression.CompressionMode]::Decompress)
                $tarDest = "$abiTmp/proot_data.tar"
                $outStream = [System.IO.File]::Create($tarDest)
                $reader.CopyTo($outStream)
                $outStream.Close()
                $reader.Close()
                $stream.Close()
                Write-Host "  Decompressed tar"
            } catch {
                Write-Host "  GZip decompression failed: $_"
            }
        }
    }

    if (Test-Path "$abiTmp/proot_data.tar") {
        Write-Host "  Looking for proot binary in tar..."
        $tarBytes = [System.IO.File]::ReadAllBytes("$abiTmp/proot_data.tar")
        $tarText = [System.Text.Encoding]::ASCII.GetString($tarBytes)
        $prootMatch = [regex]::Match($tarText, "(\./)?usr/bin/proot")
        if ($prootMatch.Success) {
            Write-Host "  Found proot binary reference"
        }
    }

    Write-Host "  [$jniAbi] Attempting direct binary copy from deb..."
    $debBytes = [System.IO.File]::ReadAllBytes($prootDeb)
    $debText = [System.Text.Encoding]::ASCII.GetString($debBytes)
    $prootRef = $debText.IndexOf("usr/bin/proot")
    if ($prootRef -ge 0) {
        Write-Host "  Found proot reference in deb at offset $prootRef"
    }

    Write-Host "  [$jniAbi] Processing complete"
}

Write-Host "`nDone"
