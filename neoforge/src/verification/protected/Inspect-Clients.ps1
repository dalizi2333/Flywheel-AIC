#Requires -Version 7.0
# Requires Windows System.Drawing. The client's tree is only opened for reading.
# Test for the specific FWS1, FWS2, FWY1 or FWY2 fixture, including decoded images and compressed entries.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string] $Asset,
    [string[]] $Clients,
    [string] $Variant,
    [string] $AvatarAsset,
    [switch] $SelfTest,
    [hashtable] $VerifiedFiles,
    [hashtable] $InstalledModHashes
)
$ErrorActionPreference = 'Stop'
if (!$SelfTest -and !$Clients.Count) { throw 'Supply -Clients or -SelfTest' }
if (!$IsWindows) { throw 'This probe requires Windows System.Drawing for decoded image checks.' }
Add-Type -AssemblyName System.Drawing.Common

if (!('Flywheel.Protected.ClientScan' -as [type])) {
    Add-Type -TypeDefinition @'
using System;
using System.IO;
using System.IO.Compression;
using System.Collections.Generic;
using System.Text;

namespace Flywheel.Protected {
public sealed class ClientScan {
    const int Chunk = 256 * 1024, Overlap = 128;
    const int Icon = 4 + 16*16*4, Parts = Icon + 32*32*4;
    readonly List<(string label, byte[] bytes)> signatures = new List<(string,byte[])>();
    readonly List<(string label, byte[] bytes)> imageRows = new List<(string,byte[])>();
    readonly Action<Stream, string> image;
    readonly byte[] buffer = new byte[Chunk + Overlap];
    long expanded;
    int members;
    public int Files, Entries, Images;
    public long Bytes;
    public int MeshSample { get; private set; } = Parts;
    public int PbrStart { get; private set; }
    public int ExtraPbrStart { get; private set; }

    public ClientScan(byte[] asset, Action<Stream,string> decode) {
        if (asset.Length < Parts + 129 || asset.Length > 180224) throw new InvalidDataException("Unexpected fixture size");
        image = decode;
        string magic = Encoding.ASCII.GetString(asset,0,4);
        signatures.Add((magic + " header and palette", asset.AsSpan(0, 96).ToArray()));
        signatures.Add(("base64 " + magic, Encoding.ASCII.GetBytes(Convert.ToBase64String(asset,0,72))));
        if (magic == "FWY1" || magic == "FWY2") {
            const int geometry = 8 + 4*128*64;
            if (asset.Length < geometry + 96 || asset[4]!=0 || asset[5]!=128 || asset[6]!=0 || asset[7]!=64)
                throw new InvalidDataException("Expected a 128x64 avatar fixture");
            Texture(asset,8,128,"palette",64);
            int end = GeometryEnd(asset);
            // Avoid signatures of zero padding, which also matches unrelated archives.
            for (int i=geometry; i+96<=end; i+=512) {
                var sample=asset.AsSpan(i,96).ToArray();
                if (new HashSet<byte>(sample).Count < 12) continue;
                signatures.Add(("mesh at " + i, sample));
                MeshSample=i;
            }
            if (MeshSample==Parts) throw new InvalidDataException("No distinctive avatar geometry");
            if (magic=="FWY2") {
                if (end>=asset.Length || asset[end]==0 || asset[end]>7)
                    throw new InvalidDataException("Invalid FWY2 flags");
                if ((asset[end]&1)!=0) {
                    PbrStart=end+1;
                    if (asset.Length-PbrStart<8*128*64) throw new InvalidDataException("Truncated FWY2 textures");
                    Texture(asset,PbrStart,128,"normal",64,true);
                    Texture(asset,PbrStart+4*128*64,128,"specular",64,true);
                }
            } else if (end!=asset.Length) throw new InvalidDataException("Trailing FWY1 bytes");
            return;
        }
        if (magic != "FWS1" && magic != "FWS2") throw new InvalidDataException("Expected an FWS or FWY fixture");
        int parts=asset[Parts], cursor=Parts+1;
        if (parts<1 || parts>32) throw new InvalidDataException("Unexpected FWS1 part count");
        for (int i=0;i<parts;i++) {
            int nameLength=asset[cursor++];
            if (nameLength<1 || nameLength>64 || cursor+nameLength+2>asset.Length)
                throw new InvalidDataException("Invalid FWS1 part header");
            cursor+=nameLength;
            int length=((asset[cursor]<<8) | asset[cursor+1])*40;
            cursor+=2;
            if (length==0 || cursor+length>asset.Length)
                throw new InvalidDataException("Invalid FWS1 geometry length");
            signatures.Add(("mesh part "+i, asset.AsSpan(cursor,Math.Min(64,length)).ToArray()));
            cursor+=length;
        }
        if (magic == "FWS2") {
            if (cursor+2048!=asset.Length) throw new InvalidDataException("Invalid FWS2 material length");
            PbrStart=cursor;
            Texture(asset,cursor,16,"normal",16,true);
            Texture(asset,cursor+1024,16,"specular",16,true);
        } else if (cursor!=asset.Length) throw new InvalidDataException("Trailing FWS1 bytes");
        // Keep overlapping reads bounded. Test the start, spaced interior slices and tail separately.
        for (int i = Parts; i + 64 <= cursor; i += 1024)
            signatures.Add(("mesh at " + i, asset.AsSpan(i,64).ToArray()));
        signatures.Add(("mesh tail", asset.AsSpan(cursor-64,64).ToArray()));
        Texture(asset,4,16,"palette");
        Texture(asset,Icon,32,"icon");
    }

    // FWY2 appends flags and optional maps after two variable-length skeletons and before any tracks.
    static int GeometryEnd(byte[] data) {
        int pos=8+4*128*64+8;
        int Take(int n) {
            if (n>data.Length-pos) throw new InvalidDataException("Truncated avatar geometry");
            pos+=n;
            return pos-n;
        }
        int U16() {
            int i=Take(2);
            return (data[i]<<8)|data[i+1];
        }
        for (int pass=0; pass<2; pass++) {
            int bones=U16();
            for (int b=0; b<bones; b++) {
                Take(data[Take(1)]+2+12); // name, parent, pivot
                int cubes=U16();
                for (int c=0; c<cubes; c++) {
                    Take(24); // origin and dimensions
                    int mask=data[Take(1)];
                    if ((mask&64)!=0) Take(24);
                    for (int bit=1; bit<=32; bit<<=1) if ((mask&bit)!=0) Take(8);
                }
            }
        }
        return pos;
    }

    // Two colourways of the same mesh share all geometry signatures.
    public void IncludeVariant(byte[] original, byte[] variant) {
        if (original.Length != variant.Length || !original.AsSpan(Parts).SequenceEqual(variant.AsSpan(Parts))
            || !original.AsSpan(0,4).SequenceEqual(variant.AsSpan(0,4)))
            throw new InvalidDataException("Variant must have the same FWS1 mesh");
        signatures.Add(("variant header",variant.AsSpan(0,96).ToArray()));
        signatures.Add(("variant base64",Encoding.ASCII.GetBytes(Convert.ToBase64String(variant,0,72))));
        Texture(variant,4,16,"variant palette");
        Texture(variant,Icon,32,"variant icon");
    }

    void Texture(byte[] asset,int start,int side,string label,int height=0,bool material=false) {
        // Pick a single colourful row section. It survives vertical flipping or embedding in an atlas.
        if (height==0) height=side;
        int best = -1, score = 0;
        for (int y=0; y<height; y++) for (int x=0; x<=side-16; x++) {
            int at = start + 4*(y*side+x);
            var colors = new HashSet<int>();
            // Material alpha carries data, not opacity. Require distinctive RGB even for alpha-free orders.
            for(int i=at; i<at+64; i+=4)
                if (material || asset[i]==255) colors.Add((asset[i+1]<<16)|(asset[i+2]<<8)|asset[i+3]);
            if (colors.Count>score) { score=colors.Count; best=at; }
        }
        if (score<4) throw new InvalidDataException("Fixture has no distinctive " + label + " row");
        foreach(string order in new[]{"ARGB","RGBA","BGRA","ABGR","RGB","BGR"}) {
            var row = new byte[16*order.Length];
            for (int i=0; i<row.Length; i++)
                row[i] = asset[best+4*(i/order.Length)+"ARGB".IndexOf(order[i%order.Length])];
            signatures.Add((label + " " + order,row));
            if (order=="BGRA") imageRows.Add((label + " " + order,row));
        }
    }

    public void IncludeAvatar(byte[] avatar) {
        var other = new ClientScan(avatar,image);
        ExtraPbrStart=other.PbrStart;
        signatures.AddRange(other.signatures);
        imageRows.AddRange(other.imageRows);
    }

    public static void RequireDistinctAvatars(byte[] first, byte[] second) {
        const int pixels = 4*128*64, skeleton = 8 + pixels + 8;
        if (first.AsSpan(8,pixels).SequenceEqual(second.AsSpan(8,pixels))
            || first.AsSpan(skeleton,GeometryEnd(first)-skeleton).SequenceEqual(second.AsSpan(skeleton,GeometryEnd(second)-skeleton)))
            throw new InvalidDataException("Split views require distinct avatar textures and geometry");
    }

    public void Match(byte[] data, int count, string path, bool decoded=false) {
        var bytes = data.AsSpan(0,count);
        foreach (var sig in decoded ? imageRows : signatures)
            if (bytes.IndexOf(sig.bytes)>=0)
                throw new InvalidDataException("Skin residue (" + sig.label + "): " + path);
    }

    // Match the same decoded rows inside the scanner. Calling PowerShell once per scanline
    // dominates the first check when TaCZ unpacks thousands of local textures at startup.
    public void MatchRows(IntPtr origin, int stride, int width, int height, string label) {
        int length = checked(width * 4);
        var row = new byte[length];
        try {
            for (int y=0; y<height; y++) {
                System.Runtime.InteropServices.Marshal.Copy(IntPtr.Add(origin, checked(y * stride)), row, 0, length);
                Match(row,length,label,true);
            }
        } finally { Array.Clear(row,0,row.Length); }
    }

    public void FileAt(string path) {
        using (var f = File.Open(path,FileMode.Open,FileAccess.Read,FileShare.ReadWrite|FileShare.Delete)) {
            Scan(f,path);
            Files++;
        }
    }

    public void Scan(Stream source,string path,int depth=0) {
        if (depth==0) { expanded=0; members=0; }
        if (depth>5 || ++members>100000) throw new InvalidDataException("Archive nesting or entry budget: " + path);
        int carry=0, kind=0;
        long size=0;
        MemoryStream copy=null;
        do {
            int n=source.Read(buffer,carry,Chunk);
            if(n==0) break;
            Bytes+=n;
            size+=n;
            if (depth>0 && (expanded+=n)>1024L*1024*1024) throw new InvalidDataException("Expansion budget: " + path);
            int total=n+carry;
            Match(buffer,total,path);
            if (size==total && kind==0 && total>=4) {
                uint tag = BitConverter.ToUInt32(buffer,0);
                if (tag==0x04034b50 || tag==0x06054b50) kind=1; // ZIP / JAR
                if ((tag&0xffffff)==0x088b1f) kind=2; // gzip
                if (tag==0x474e5089 || tag==0x38464947 || (tag&0xffff)==0x4d42) kind=3; // PNG / GIF / BMP
                if (kind!=0 && !source.CanSeek) {
                    copy=new MemoryStream();
                    copy.Write(buffer,0,carry);
                }
            }
            if (copy!=null) {
                if (size>64L*1024*1024) throw new InvalidDataException("Nested container too large: " + path);
                copy.Write(buffer,carry,n);
            }
            carry=Math.Min(total,Overlap);
            Buffer.BlockCopy(buffer,total-carry,buffer,0,carry);
        } while(true);
        if (kind==0) return;
        var input=copy ?? source;
        input.Position=0;
        if (kind==1) {
            using (var zip=new ZipArchive(input,ZipArchiveMode.Read,true))
                foreach(var entry in zip.Entries) {
                    Entries++;
                    using(var member=entry.Open()) Scan(member,path+"!"+entry.FullName,depth+1);
                }
        } else if (kind==2) {
            Entries++;
            using (var gz=new GZipStream(input,CompressionMode.Decompress,true)) Scan(gz,path+"!gzip",depth+1);
        } else {
            Images++;
            image(input,path);
        }
    }
}
}
'@
}

# Decode lossless images in memory. Check BGRA rows, including images whose original PNG filter or
# palette is different. The same callback runs for standalone images and compressed archive members.
$decode = [Action[IO.Stream,string]] {
    param($stream,$label)
    $bmp = [Drawing.Bitmap]::new($stream)
    try {
        if ($bmp.Width -lt 16) { return }
        if ([long]$bmp.Width * $bmp.Height -gt 16777216) { throw "Image pixel budget exceeded in $label" }
        $bounds = [Drawing.Rectangle]::new(0,0,$bmp.Width,$bmp.Height)
        $bits = $bmp.LockBits($bounds,[Drawing.Imaging.ImageLockMode]::ReadOnly,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
        try {
            $scan.MatchRows($bits.Scan0,$bits.Stride,$bmp.Width,$bmp.Height,"$label (decoded)")
        } finally { $bmp.UnlockBits($bits) }
    } finally { $bmp.Dispose() }
}
$fixture = Get-Item -LiteralPath $Asset -Force
if ($fixture.PSIsContainer -or $fixture.Length -gt 180224) { throw 'Expected a bounded FWS or FWY file' }
$data = [IO.File]::ReadAllBytes($fixture.FullName)
$scan = [Flywheel.Protected.ClientScan]::new($data,$decode)
$magic = [Text.Encoding]::ASCII.GetString($data,0,4)
$avatar = $magic -cin 'FWY1','FWY2'
if ($Variant) {
    if ($magic -cne 'FWS1') { throw 'Variants are for FWS1 probes only' }
    $other = Get-Item -LiteralPath $Variant -Force
    if ($other.Length -ne $fixture.Length) { throw 'Unexpected variant size' }
    $variantData = [IO.File]::ReadAllBytes($other.FullName)
    $scan.IncludeVariant($data,$variantData)
}

# Use one file read, archive expansion and image decode for both sets of signatures.
if ($AvatarAsset) {
    $extra = Get-Item -LiteralPath $AvatarAsset -Force
    if ($Variant -or $extra.PSIsContainer -or $extra.Length -lt 4 -or $extra.Length -gt 180224) {
        throw 'Expected one primary fixture and an additional FWY1 or FWY2'
    }
    $extraData = [IO.File]::ReadAllBytes($extra.FullName)
    $extraMagic = [Text.Encoding]::ASCII.GetString($extraData,0,4)
    if ($extraMagic -cnotin 'FWY1','FWY2') { throw 'Expected FWY1 or FWY2 for -AvatarAsset' }
    $scan.IncludeAvatar($extraData)
    if ($avatar) { [Flywheel.Protected.ClientScan]::RequireDistinctAvatars($data,$extraData) }
}

# Share a fresh table only across the phases of a single run. Never cache the bytes or
# skip the content check, even for identical file names, lengths and write times.
function Get-ClientFileDigest([string] $Path) {
    $share = [IO.FileShare]::ReadWrite -bor [IO.FileShare]::Delete
    $stream = [IO.File]::Open($Path,[IO.FileMode]::Open,[IO.FileAccess]::Read,$share)
    try { [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($stream)) }
    finally { $stream.Dispose() }
}
if ($null -ne $VerifiedFiles) {
    $inputAsset = [IO.MemoryStream]::new($data,$false)
    try { $assetHash = (Get-FileHash -Algorithm SHA256 -InputStream $inputAsset).Hash }
    finally { $inputAsset.Dispose() }
    if ($AvatarAsset) { $assetHash += [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($extraData)) }
    if ($Variant) { $assetHash += [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($variantData)) }
}

if ($SelfTest) {
    # All synthetic positives live only in MemoryStreams. No temporary asset is created on disk.
    function Assert-ResidueDetected([IO.MemoryStream] $sample, [string] $expected) {
        $sample.Position = 0
        try { $scan.Scan($sample,"test-$expected") }
        catch {
            if ($_.Exception.ToString().Contains("Skin residue ($expected")) { return }
            throw
        }
        throw "Inspection missed the $expected fixture"
    }
    Assert-ResidueDetected ([IO.MemoryStream]::new($data)) "$magic header"
    if ($Variant) {
        Assert-ResidueDetected ([IO.MemoryStream]::new($variantData,0,96,$false)) 'variant header'
        Write-Output 'PROTECTED_VARIANT_SELF_TEST_PASS'
    }
    $sample = [IO.MemoryStream]::new()
    $sample.SetLength(256KB-23)
    $sample.Position = $sample.Length
    $sample.Write($data,$scan.MeshSample,96)
    Assert-ResidueDetected $sample 'mesh'
    $sample = [IO.MemoryStream]::new()
    $zip = [IO.Compression.ZipArchive]::new($sample,[IO.Compression.ZipArchiveMode]::Create,$true)
    try {
        $gzip = [IO.Compression.GZipStream]::new($zip.CreateEntry('data').Open(),[IO.Compression.CompressionMode]::Compress)
        try {
            if ($avatar) { $gzip.Write($data,8,4*128*64) } else { $gzip.Write($data,4,1024) }
        } finally { $gzip.Dispose() }
    } finally { $zip.Dispose() }
    Assert-ResidueDetected $sample 'palette'
    function Assert-ImageResidue([byte[]] $pixels, [int] $start, [int] $width, [int] $height, [string] $tag) {
        $sample = [IO.MemoryStream]::new()
        $image = [Drawing.Bitmap]::new($width,$height)
        try {
            for ($i=0; $i -lt $width*$height; $i++) {
                $at = $start+4*$i
                $color = [Drawing.Color]::FromArgb($pixels[$at],$pixels[$at+1],$pixels[$at+2],$pixels[$at+3])
                $image.SetPixel($i%$width,[Math]::Floor($i/$width),$color)
            }
            $image.Save($sample,[Drawing.Imaging.ImageFormat]::Png)
        } finally { $image.Dispose() }
        Assert-ResidueDetected $sample "$tag BGRA"
    }
    function Assert-MaterialResidue([byte[]] $pixels, [int] $start, [int] $width, [int] $height) {
        foreach ($tag in 'normal','specular') {
            Assert-ResidueDetected ([IO.MemoryStream]::new($pixels,$start,4*$width*$height,$false)) "$tag ARGB"
            Assert-ImageResidue $pixels $start $width $height $tag
            $start += 4*$width*$height
        }
    }
    function Test-PbrSignatures([byte[]] $fixtureBytes, [int] $start) {
        if (!$start) { return }
        $item = [Text.Encoding]::ASCII.GetString($fixtureBytes,0,4) -ceq 'FWS2'
        $w, $h = if ($item) { 16,16 } else { 128,64 }
        Assert-MaterialResidue $fixtureBytes $start $w $h
        # Repeat both checks without a single opaque texel in either map.
        $low = $fixtureBytes.Clone()
        for ($at=$start; $at -lt $start+8*$w*$h; $at+=4) { $low[$at] = 1 }
        $scan = [Flywheel.Protected.ClientScan]::new($low,$decode)
        Assert-MaterialResidue $low $start $w $h
        Write-Output 'PROTECTED_PBR_SELF_TEST_PASS raw=4 png=4'
    }
    if ($avatar) { Assert-ImageResidue $data 8 128 64 'palette' }
    else { Assert-ImageResidue $data 1028 32 32 'icon' }
    Test-PbrSignatures $data $scan.PbrStart
    if ($AvatarAsset) {
        Assert-ResidueDetected ([IO.MemoryStream]::new($extraData,0,96,$false)) "$extraMagic header"
        Test-PbrSignatures $extraData $scan.ExtraPbrStart
        if ($avatar) { Write-Output 'SPLIT_INSPECTION_SELF_TEST_PASS' }
        else { Write-Output 'PROTECTED_COMBINED_SELF_TEST_PASS' }
    }
    $scan.Scan([IO.MemoryStream]::new([byte[]]::new(2048)),'empty-cache')
    Write-Output 'PROTECTED_INSPECTION_SELF_TEST_PASS positives=4 negatives=1'
}

foreach ($dir in $Clients) {
    $root = Get-Item -LiteralPath $dir -Force
    if (!$root.PSIsContainer -or $root.LinkType) { throw "Expected a client directory at $dir" }
    $scan = [Flywheel.Protected.ClientScan]::new($data,$decode)
    if ($Variant) { $scan.IncludeVariant($data,$variantData) }
    if ($AvatarAsset) { $scan.IncludeAvatar($extraData) }
    $reused = 0
    $installed = 0
    foreach ($item in Get-ChildItem -LiteralPath $root.FullName -Recurse -Force) {
        if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Unexpected link $($item.FullName)" }
        if (!$item.PSIsContainer) {
            try {
                # An exact input JAR match proves no bytes were added. Avoid unpacking the
                # unrelated high-resolution art. Always inspect new files, databases and caches.
                if ($InstalledModHashes -and $item.Extension -eq '.jar' -and
                    $item.Directory.FullName -eq (Join-Path $root.FullName 'mods') -and $InstalledModHashes.ContainsKey($item.Name)) {
                    if ((Get-ClientFileDigest $item.FullName) -cne $InstalledModHashes[$item.Name]) { throw 'Installed mod changed' }
                    $installed++
                    continue
                }
                if ($null -eq $VerifiedFiles -or $item.Length -lt 48) {
                    $scan.FileAt($item.FullName)
                    continue
                }
                $key = "$assetHash|$($fixture.FullName)|$($root.FullName)|$($item.FullName)"
                $length = $item.Length
                $write = $item.LastWriteTimeUtc
                $before = Get-ClientFileDigest $item.FullName
                $item.Refresh()
                if ($VerifiedFiles[$key] -ceq $before -and $item.Length -eq $length -and $item.LastWriteTimeUtc -eq $write) {
                    $reused++
                    continue
                }
                $VerifiedFiles.Remove($key)
                $scan.FileAt($item.FullName)
                $after = Get-ClientFileDigest $item.FullName
                $item.Refresh()
                if ($before -ceq $after -and $item.Length -eq $length -and $item.LastWriteTimeUtc -eq $write) {
                    $VerifiedFiles[$key] = $after
                }
            }
            catch { throw "Inspection failed for $($item.FullName): $($_.Exception.Message)" }
        }
    }
    if ($InstalledModHashes -and $installed -ne $InstalledModHashes.Count) { throw "Missing original inputs in $dir" }
    $cacheStats = if ($null -ne $VerifiedFiles) { " sha256Reused=$reused" }
    $fixtures = if ($AvatarAsset) { "$magic+$extraMagic" } else { $magic }
    Write-Output "PROTECTED_CLIENT_DISK_PASS $($root.Name) files=$($scan.Files + $reused) unchangedInputs=$installed entries=$($scan.Entries) images=$($scan.Images) scannedBytes=$($scan.Bytes)$cacheStats fixture=$fixtures"
}
