# Invoked by Firebase emulators:exec after installing the isolated Android test build.
param([string]$Serial = $env:ANDROID_SERIAL, [string]$Adb = 'adb', [switch]$Ledger)
$ErrorActionPreference = 'Stop'
$package = 'vn.edu.hust.spendnote.authtest'
$runId = [Guid]::NewGuid().ToString('N')
if ($env:FIREBASE_AUTH_EMULATOR_HOST -ne '127.0.0.1:9099' -or $env:FIRESTORE_EMULATOR_HOST -ne '127.0.0.1:8080') {
    throw 'Run this script through firebase emulators:exec --project demo-spendnote --only auth,firestore.'
}
$device = @()
if ($Serial) { $device = @('-s', $Serial) }

function Invoke-Adb([string[]]$Arguments) {
    $result = & $Adb @device @Arguments
    if ($LASTEXITCODE -ne 0) { throw "ADB command failed: $Arguments" }
    return $result
}

function Test-AndroidFlow([string]$Class, [string]$Method) {
    $case = "vn.edu.hust.spendnote.${Class}#$Method"
    $result = Invoke-Adb @('shell', 'am', 'instrument', '-w', '-e', 'class', $case,
        '-e', 'runId', $runId, "$package.test/androidx.test.runner.AndroidJUnitRunner")
    $result | Write-Output
    if (($result -join "`n") -notmatch 'OK \(1 test\)') { throw "Failed: $Method" }
}

function Clear-TestApp {
    if ((Invoke-Adb @('shell', 'pm', 'clear', $package)) -notcontains 'Success') {
        throw 'Could not reset the isolated test app'
    }
}

if ((Invoke-Adb @('shell', 'getprop', 'ro.kernel.qemu')) -ne '1') { throw 'Select an Android Virtual Device' }
$ports = @()
try {
    foreach ($port in @('tcp:9099', 'tcp:8080')) {
        Invoke-Adb @('reverse', '--no-rebind', $port, $port)
        $ports += $port
    }
    Clear-TestApp
    if ($Ledger) {
        Test-AndroidFlow 'LedgerFlowTest' 'cachedEmptyPendingAckAndRollback'
        Test-AndroidFlow 'LedgerFlowTest' 'orderedHistoryRotationRemoteChangesAndAccountSwitch'
    } else {
        Test-AndroidFlow 'AccountFlowTest' 'registerSwitchAndReset'
        Clear-TestApp
        Test-AndroidFlow 'AccountFlowTest' 'loginOnCleanInstall'
    }
} finally {
    foreach ($port in $ports) { Invoke-Adb @('reverse', '--remove', $port) }
}
if (!$Ledger) { Test-AndroidFlow 'AccountFlowTest' 'reopenOffline' }
