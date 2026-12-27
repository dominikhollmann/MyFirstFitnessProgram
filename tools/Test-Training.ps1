[CmdletBinding()]
param([string]$Scenario='Check')
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$env:ANDROID_USER_HOME=Join-Path $root 'work/android'
$adb=Join-Path $root 'work/sdk/platform-tools/adb.exe'
function Invoke-TrainingDevice {
    $result=& $adb -s emulator-5564 @args
    if ($LASTEXITCODE) {throw "adb failed ($args)"}
    $result
}
if ((Invoke-TrainingDevice emu avd name | Select-Object -First 1) -ne 'TrainingPixel') {
    throw 'Only the TrainingPixel emulator is supported.'
}
function Get-TrainingScreen {
    for ($i=0; $i -lt 4; $i++) {
        Start-Sleep -Milliseconds 400
        $result=Invoke-TrainingDevice shell uiautomator dump /sdcard/training-test.xml
        if ($result -match 'dumped') {
            $xml=[xml]((Invoke-TrainingDevice exec-out cat /sdcard/training-test.xml) -join '')
            $nodes=$xml.SelectNodes('//node[@package="de.myfirstfitness.training"]')
            if ($nodes.Count -gt 0) {return $nodes}
        }
    }
    throw "Training UI unavailable"
}
function Find-TrainingControl([string]$Label) {
    $screen=Get-TrainingScreen
    $node=$screen | Where-Object { $_.text -eq $Label -or $_.'content-desc' -eq $Label } | Select-Object -First 1
    if (!$node) {throw "Missing $Label. Visible elements: $($screen.text -join ' ')"}
    $node
}
function Select-TrainingControl([string]$Label) {
    $node=Find-TrainingControl $Label
    if ($node.bounds -notmatch '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$') {throw 'No bounds'}
    $x=[int](([int]$Matches[1]+[int]$Matches[3])/2)
    $y=[int](([int]$Matches[2]+[int]$Matches[4])/2)
    Invoke-TrainingDevice shell input tap $x $y
}
function Assert-TrainingControl([string]$Label) {
    $null=Find-TrainingControl $Label
    Write-Output "OK $Label"
}
switch ($Scenario) {
    'Helpers' { }
    'Check' {
        Assert-TrainingControl 'Heute'
        Assert-TrainingControl 'Kalender'
        Assert-TrainingControl 'Statistik'
    }
    'Discard' {
        $entry=if((Get-TrainingScreen).text -contains '+ Freies Training') { '+ Freies Training' } else { 'Freies Training' }
        Select-TrainingControl $entry
        Select-TrainingControl 'Laufen'
        # GPS may become ready between reading the screen and tapping the start button.
        if((Get-TrainingScreen).text -contains 'Sofort starten') {
            try { Select-TrainingControl 'Sofort starten' }
            catch {
                if ($_.Exception.Message -notlike 'Missing Sofort starten.*') { throw }
                Assert-TrainingControl 'Pause'
            }
        }
        Select-TrainingControl 'Pause'
        Assert-TrainingControl 'Fortsetzen'
        Select-TrainingControl 'Stopp'
        Select-TrainingControl 'Training verwerfen'
        Select-TrainingControl 'Abbrechen'
        Assert-TrainingControl 'Fortsetzen'
        Select-TrainingControl 'Stopp'
        Select-TrainingControl 'Training verwerfen'
        Select-TrainingControl 'Verwerfen'
        Assert-TrainingControl $entry
        Select-TrainingControl 'Statistik'
        Assert-TrainingControl 'Noch keine passenden Aktivitäten.'
        Select-TrainingControl 'Heute'
    }
    'Previous' {
        Select-TrainingControl 'Rumpftraining'
        Select-TrainingControl 'Training starten'
        Select-TrainingControl 'Pause'
        Select-TrainingControl 'Satz bestätigen'
        Select-TrainingControl 'Trainingsmenü'
        Select-TrainingControl 'Vorheriger Abschnitt'
        Assert-TrainingControl 'Fortsetzen'
        Assert-TrainingControl '10'
        Select-TrainingControl 'Stopp'
        Select-TrainingControl 'Training verwerfen'
        Select-TrainingControl 'Verwerfen'
        Assert-TrainingControl 'Rumpftraining'
    }
    default {throw 'Expected Check, Discard or Previous'}
}
