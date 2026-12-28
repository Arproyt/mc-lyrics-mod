# Converts one sound file to WAV with the codecs built into Windows. Paths come in as environment variables,
# so no name can be mistaken for code. Same writing rules as media-session.ps1.
$ErrorActionPreference = 'Stop';
Add-Type -AssemblyName System.Runtime.WindowsRuntime;
$null = [Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime];
$null = [Windows.Storage.StorageFolder, Windows.Storage, ContentType = WindowsRuntime];
$null = [Windows.Media.Transcoding.MediaTranscoder, Windows.Media.Transcoding, ContentType = WindowsRuntime];
$null = [Windows.Media.MediaProperties.MediaEncodingProfile, Windows.Media.MediaProperties, ContentType = WindowsRuntime];
$all = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 };
$op = @($all | Where-Object { $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0];
$act = @($all | Where-Object { $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncActionWithProgress`1' })[0];
function Wait-Op($o, $type) { $t = $op.MakeGenericMethod($type).Invoke($null, @($o)); $t.Wait(); $t.Result };
$src = Wait-Op ([Windows.Storage.StorageFile]::GetFileFromPathAsync($env:VOXLE_IN)) ([Windows.Storage.StorageFile]);
$dir = Wait-Op ([Windows.Storage.StorageFolder]::GetFolderFromPathAsync($env:VOXLE_DIR)) ([Windows.Storage.StorageFolder]);
$dst = Wait-Op ($dir.CreateFileAsync($env:VOXLE_OUT, [Windows.Storage.CreationCollisionOption]::ReplaceExisting)) ([Windows.Storage.StorageFile]);
$profile = [Windows.Media.MediaProperties.MediaEncodingProfile]::CreateWav([Windows.Media.MediaProperties.AudioEncodingQuality]::High);
$tr = New-Object Windows.Media.Transcoding.MediaTranscoder;
$ready = Wait-Op ($tr.PrepareFileTranscodeAsync($src, $dst, $profile)) ([Windows.Media.Transcoding.PrepareTranscodeResult]);
if (-not $ready.CanTranscode) { exit 3 };
$act.MakeGenericMethod([double]).Invoke($null, @($ready.TranscodeAsync())).Wait();
exit 0;
