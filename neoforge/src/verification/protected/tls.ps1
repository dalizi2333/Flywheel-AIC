# Disposable certificates for this single loopback PostgreSQL cluster. No system trust changes.
using namespace System.Security.Cryptography
using namespace System.Security.Cryptography.X509Certificates

function New-ProbeCertificateRequest([string] $Name, [RSA] $Key, [bool] $Issuer) {
    $request = [CertificateRequest]::new("CN=$Name", $Key, [HashAlgorithmName]::SHA256, [RSASignaturePadding]::Pkcs1)
    $request.CertificateExtensions.Add([X509BasicConstraintsExtension]::new($Issuer, $false, 0, $true))
    $usage = if ($Issuer) { [X509KeyUsageFlags]::KeyCertSign } else {
        [X509KeyUsageFlags]::DigitalSignature -bor [X509KeyUsageFlags]::KeyEncipherment
    }
    $request.CertificateExtensions.Add([X509KeyUsageExtension]::new($usage, $true))
    if (!$Issuer) {
        $names = [SubjectAlternativeNameBuilder]::new()
        $names.AddDnsName($Name)
        $request.CertificateExtensions.Add($names.Build())
        $purposes = [OidCollection]::new()
        $null = $purposes.Add([Oid]::new('1.3.6.1.5.5.7.3.1'))
        $request.CertificateExtensions.Add([X509EnhancedKeyUsageExtension]::new($purposes, $false))
    }
    return $request
}

function Initialize-ProbeTls([string] $Data) {
    $start = [DateTimeOffset]::UtcNow.AddMinutes(-5)
    $end = $start.AddDays(1)
    $serverKey = [RSA]::Create(2048)
    try {
        foreach ($issuer in 'probe','untrusted') {
            $authorityKey = [RSA]::Create(2048)
            $ca = $null
            try {
                $authority = New-ProbeCertificateRequest "$issuer CA" $authorityKey $true
                $ca = $authority.CreateSelfSigned($start, $end)
                [IO.File]::WriteAllText("$Data/$issuer.crt", $ca.ExportCertificatePem())
                if ($issuer -ne 'probe') { continue }
                # First present a trusted certificate for a different DNS name. The positive
                # run switches to the same key and CA with a valid localhost identity.
                foreach ($name in 'wrong.invalid','localhost') {
                    $request = New-ProbeCertificateRequest $name $serverKey $false
                    $certificate = $request.Create($ca, $start, $end, [RandomNumberGenerator]::GetBytes(16))
                    try {
                        $file = if ($name -eq 'localhost') { 'next.crt' } else { 'server.crt' }
                        [IO.File]::WriteAllText("$Data/$file", $certificate.ExportCertificatePem())
                    } finally { $certificate.Dispose() }
                }
            } finally {
                if ($ca) { $ca.Dispose() }
                $authorityKey.Dispose()
            }
        }
        [IO.File]::WriteAllText("$Data/server.key", $serverKey.ExportPkcs8PrivateKeyPem())
    } finally { $serverKey.Dispose() }
    Add-Content -LiteralPath "$Data/postgresql.conf" -Value 'ssl = on' -Encoding ascii
    Set-Content -LiteralPath "$Data/pg_hba.conf" -Encoding ascii -Value @(
        'hostssl all all 127.0.0.1/32 scram-sha-256',
        'hostssl all all ::1/128 scram-sha-256'
    )
}
