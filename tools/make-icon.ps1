# Genera el icono de la aplicacion, app\src-tauri\icons\icon.ico: logo "{}" del diseno Pro Developer Studio
# (fondo #111214, acento #4A88C7). Frames 16, 32, 48 y 256 px en PNG dentro del .ico.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$Root = Split-Path -Parent $PSScriptRoot
$Out  = Join-Path $Root 'app\src-tauri\icons\icon.ico'
New-Item -ItemType Directory -Force (Split-Path -Parent $Out) | Out-Null

function New-Frame([int]$Size) {
    $bmp = New-Object System.Drawing.Bitmap($Size, $Size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    try {
        $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
        $g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
        $g.Clear([System.Drawing.Color]::Transparent)

        $s = [single]($Size - 1)
        $d = [single]($Size * 0.36)
        $path = New-Object System.Drawing.Drawing2D.GraphicsPath
        $path.AddArc(0, 0, $d, $d, 180, 90)
        $path.AddArc($s - $d, 0, $d, $d, 270, 90)
        $path.AddArc($s - $d, $s - $d, $d, $d, 0, 90)
        $path.AddArc(0, $s - $d, $d, $d, 90, 90)
        $path.CloseFigure()
        $bg = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(0x11, 0x12, 0x14))
        $g.FillPath($bg, $path)

        $font = New-Object System.Drawing.Font('Consolas', [single]($Size * 0.46), [System.Drawing.FontStyle]::Bold, [System.Drawing.GraphicsUnit]::Pixel)
        $fg = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(0x4A, 0x88, 0xC7))
        $fmt = New-Object System.Drawing.StringFormat
        $fmt.Alignment = [System.Drawing.StringAlignment]::Center
        $fmt.LineAlignment = [System.Drawing.StringAlignment]::Center
        $rect = New-Object System.Drawing.RectangleF(0, 0, [single]$Size, [single]$Size)
        $g.DrawString('{}', $font, $fg, $rect, $fmt)

        $ms = New-Object System.IO.MemoryStream
        $bmp.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
        return ,($ms.ToArray())
    }
    finally {
        $g.Dispose()
        $bmp.Dispose()
    }
}

$images = @()
foreach ($size in 16, 32, 48, 256) {
    $images += ,([pscustomobject]@{ Size = $size; Data = (New-Frame $size) })
}

$ms = New-Object System.IO.MemoryStream
$bw = New-Object System.IO.BinaryWriter($ms)
$bw.Write([uint16]0)
$bw.Write([uint16]1)
$bw.Write([uint16]$images.Count)
$offset = 6 + 16 * $images.Count
foreach ($img in $images) {
    $w = if ($img.Size -ge 256) { 0 } else { $img.Size }
    $bw.Write([byte]$w)
    $bw.Write([byte]$w)
    $bw.Write([byte]0)
    $bw.Write([byte]0)
    $bw.Write([uint16]1)
    $bw.Write([uint16]32)
    $bw.Write([uint32]$img.Data.Length)
    $bw.Write([uint32]$offset)
    $offset += $img.Data.Length
}
foreach ($img in $images) { $bw.Write([byte[]]$img.Data) }
$bw.Flush()
[System.IO.File]::WriteAllBytes($Out, $ms.ToArray())
$bw.Dispose()
Write-Host "Icono generado: $Out ($((Get-Item $Out).Length) bytes)"
