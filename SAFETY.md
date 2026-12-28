# Is this safe?

You shouldn't have to take anyone's word for it. This page says what Voxle does on your computer and where in the code
to check it.

## Where it connects

Every address is in one place: `Endpoints` in `core/src/main/java/dev/voxle/core/Voxle.java`. All requests go through
`util/Http.java`.

| Address | When | What is sent |
|---|---|---|
| lrclib.net | A song starts, if online lyrics are on | Title, artist, album, length |
| api.deezer.com | Searching, charts, pictures, samples | What you typed; song and artist names, if pictures are on |
| discoveryprovider.audius.co | Searching free songs | What you typed |
| musicbrainz.org, www.wikidata.org, www.theaudiodb.com | You play a song from search and Spotify isn't connected | The recording's public code, title and artist |
| itunes.apple.com | You paste an Apple Music album link | The album's number |
| YouTube (www.youtube.com, googleapis.com, i.ytimg.com) | You add a playlist, a link or a key | The playlist or video, for its names and pictures; your key, only to Google |
| Spotify | You connect your account | Signing in happens on Spotify's own page; Voxle never sees your password |
| Discord, on your own computer | You switch the status on | The song's name |

Covers and artist pictures load from the addresses these services give (Deezer, Audius and Spotify picture servers).

There is no Voxle server, no analytics, no ads and no automatic update.

## What it reads and writes

- Reads the music folders you add, and your Music, Downloads, Desktop and Documents folders to suggest where music might be.
- Writes to the `voxle` folder in the game's folder, to a temporary folder for songs that are streaming, and the Spotify
  connection to `.voxle` in your user folder.
- Never changes or deletes your music.

## Programs it starts

| What | Why | Where |
|---|---|---|
| Windows PowerShell | To ask Windows which song a desktop player or browser is playing, to open the file window, and to decode formats Java can't | `core/src/main/resources/voxle/*.ps1`, readable text |
| ffmpeg, if you have it | To decode rare formats | `audio/Converter.java` |
| Your browser | To open a song or a sign-in page | `openUrl` in the two `Platform` classes |

## In the game

It draws on the screen and in the sky. It sends nothing to servers and doesn't touch movement, combat or packets. For
Bed Wars mode it reads the title of the scoreboard that is already on your screen, and whether you were just hurt, to
turn itself down.

## Checking a file you were given

Compare its SHA-256 with the one in `SHA256SUMS` next to the release:

    certutil -hashfile voxle-1.8.9-fabric-ornithe-0.5.0.jar SHA256

A JAR is a ZIP: open it with 7-Zip to see everything inside, or with a decompiler to compare it with this source.
