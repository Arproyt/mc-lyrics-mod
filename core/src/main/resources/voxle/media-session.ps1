# Reads and controls the current Windows media session (GlobalSystemMediaTransportControls).
# Sent to powershell.exe as one line: end every statement with ; or a brace, use no double quotes,
# and keep comments on their own line. Exits when its input closes, so it cannot outlive Minecraft.
$ErrorActionPreference = 'SilentlyContinue';
$utf8 = New-Object System.Text.UTF8Encoding($false);
$out = New-Object System.IO.StreamWriter([Console]::OpenStandardOutput(), $utf8);
$out.AutoFlush = $true;
$in = New-Object System.IO.StreamReader([Console]::OpenStandardInput(), $utf8);
Add-Type -AssemblyName System.Runtime.WindowsRuntime;
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime];
$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime];
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0];
function Wait-Op($op, $type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); if ($t.Wait(3000)) { $t.Result } };
$mgrType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager];
$propType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties];
$mgr = Wait-Op ($mgrType::RequestAsync()) $mgrType;
$want = ''; $lastKey = ''; $artTries = 0;
$read = $in.ReadLineAsync();
while ($true) {
$all = @($mgr.GetSessions());
$s = $null;
if ($want) { $s = $all | Where-Object { $_.SourceAppUserModelId -eq $want } | Select-Object -First 1 };
if (-not $s) { $s = $mgr.GetCurrentSession() };
while ($read.IsCompleted) {
$c = $read.Result;
if ($null -eq $c) { exit };
if ($c.StartsWith('app ')) { $want = $c.Substring(4).Trim() };
if ($s) {
if ($c -eq 'play') { $null = Wait-Op ($s.TryPlayAsync()) ([bool]) };
if ($c -eq 'pause') { $null = Wait-Op ($s.TryPauseAsync()) ([bool]) };
if ($c -eq 'next') { $null = Wait-Op ($s.TrySkipNextAsync()) ([bool]) };
if ($c -eq 'previous') { $null = Wait-Op ($s.TrySkipPreviousAsync()) ([bool]) };
if ($c.StartsWith('seek ')) { $null = Wait-Op ($s.TryChangePlaybackPositionAsync([long]$c.Substring(5) * 10000)) ([bool]) };
};
$read = $in.ReadLineAsync();
};
$o = [ordered]@{ apps = @($all | ForEach-Object { $_.SourceAppUserModelId }) };
if ($s) {
$m = Wait-Op ($s.TryGetMediaPropertiesAsync()) $propType;
$t = $s.GetTimelineProperties();
$i = $s.GetPlaybackInfo();
$playing = $i.PlaybackStatus.ToString() -eq 'Playing';
$pos = $t.Position.TotalMilliseconds;
$rate = 1.0;
if ($i.PlaybackRate) { $rate = [double]$i.PlaybackRate };
$now = [DateTimeOffset]::UtcNow;
if ($playing -and $t.LastUpdatedTime.Year -gt 2000) { $pos += ($now - $t.LastUpdatedTime).TotalMilliseconds * $rate };
$o.at = $now.ToUnixTimeMilliseconds(); $o.rate = $rate;
$o.app = $s.SourceAppUserModelId; $o.title = $m.Title; $o.artist = $m.Artist; $o.album = $m.AlbumTitle;
$o.playing = $playing; $o.position = [long]$pos; $o.duration = [long]($t.EndTime - $t.StartTime).TotalMilliseconds;
$o.canSeek = [bool]$i.Controls.IsPlaybackPositionEnabled;
$key = $o.app + $m.Artist + $m.Title;
if ($key -ne $lastKey) { $lastKey = $key; $artTries = 3 };
if ($artTries -gt 0 -and $m.Thumbnail) {
$artTries--;
$ras = Wait-Op ($m.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType]);
if ($ras) {
$ms = New-Object System.IO.MemoryStream;
$st = [System.IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($ras);
$st.CopyTo($ms);
$o.art = [Convert]::ToBase64String($ms.ToArray());
$st.Dispose();
};
};
};
$out.WriteLine(($o | ConvertTo-Json -Compress));
Start-Sleep -Milliseconds 350;
}
