# Run interactively under Windows with a microphone and speakers/headphones.
$ErrorActionPreference = 'Stop'
$folder = (Resolve-Path (Join-Path $PSScriptRoot '../datasets/holdout')).Path
$samples = Get-Content -LiteralPath (Join-Path $folder 'manifest.json') -Encoding UTF8 -Raw | ConvertFrom-Json
Add-Type -Namespace SpendNote -Name WaveRecorder -MemberDefinition @'
[System.Runtime.InteropServices.DllImport("winmm.dll", CharSet = System.Runtime.InteropServices.CharSet.Unicode)]
public static extern int mciSendString(string command, System.Text.StringBuilder result, int capacity, IntPtr callback);
[System.Runtime.InteropServices.DllImport("winmm.dll", CharSet = System.Runtime.InteropServices.CharSet.Unicode)]
public static extern bool mciGetErrorString(int code, System.Text.StringBuilder message, int capacity);
'@

function Invoke-WaveCommand([string]$Command) {
    $code = [SpendNote.WaveRecorder]::mciSendString($Command, $null, 0, [IntPtr]::Zero)
    if ($code) {
        $message = New-Object System.Text.StringBuilder 256
        [void][SpendNote.WaveRecorder]::mciGetErrorString($code, $message, $message.Capacity)
        throw "$Command ($code) $message"
    }
}

foreach ($sample in $samples) {
    $destination = Join-Path $folder $sample.file
    if (Test-Path -LiteralPath $destination) { continue }
    Write-Host "`n$($sample.file)  $($sample.prompt)"
    $tempWave = Join-Path ([IO.Path]::GetTempPath()) ("spendnote-" + [guid]::NewGuid() + ".wav")
    try {
        while (!(Test-Path -LiteralPath $destination)) {
            [void](Read-Host 'Press Enter to start recording')
            Invoke-WaveCommand 'open new type waveaudio alias s14'
            try {
                Invoke-WaveCommand 'set s14 format tag pcm channels 1 samplespersec 16000 bitspersample 16 alignment 2 bytespersec 32000'
                Invoke-WaveCommand 'record s14'
                [void](Read-Host 'Speak now. Press Enter when finished')
                Invoke-WaveCommand 'stop s14'
                Invoke-WaveCommand ('save s14 "' + $tempWave + '"')
            } finally {
                Invoke-WaveCommand 'close s14'
            }
            $player = New-Object System.Media.SoundPlayer $tempWave
            try { $player.PlaySync() } finally { $player.Dispose() }
            if ((Read-Host 'Heard the full prompt clearly? y = keep, Enter = retry') -eq 'y') {
                [IO.File]::Copy($tempWave, $destination, $false)
            }
            Remove-Item -LiteralPath $tempWave
        }
    } finally {
        if (Test-Path -LiteralPath $tempWave) { Remove-Item -LiteralPath $tempWave }
    }
}
Write-Host "Finished. WAV files are in $folder"
