# Opens Windows' own file or folder window and prints the choice as UTF-8.
$ErrorActionPreference = 'Stop';
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false);
Add-Type -AssemblyName System.Windows.Forms;
$owner = New-Object System.Windows.Forms.Form;
$owner.TopMost = $true;
$owner.ShowInTaskbar = $false;
$owner.Opacity = 0;
$owner.StartPosition = 'CenterScreen';
$owner.Show();
$owner.Activate();
if ($env:VOXLE_PICK -eq 'folder') { $d = New-Object System.Windows.Forms.FolderBrowserDialog; $d.Description = $env:VOXLE_TITLE } else { $d = New-Object System.Windows.Forms.OpenFileDialog; $d.Title = $env:VOXLE_TITLE; $d.Filter = $env:VOXLE_FILTER };
$r = $d.ShowDialog($owner);
if ($r -eq [System.Windows.Forms.DialogResult]::OK) { if ($env:VOXLE_PICK -eq 'folder') { [Console]::Out.Write($d.SelectedPath) } else { [Console]::Out.Write($d.FileName) } };
$owner.Close();
