# Streaming from Usenet (optional)

WalkerLab can add a movie or show as **Stream** instead of **Keep**. A streamed title still shows up in Radarr/Sonarr and in Plex or Jellyfin like any other title. The difference is that nothing is downloaded to your disk: the file is a link that plays straight from Usenet when you press play.

This is entirely optional and off by default. It only switches on when you turn on the **InfiniDysk** section in Settings. Until then WalkerLab works exactly as it always has, with no Keep/Stream choice and no Streaming badges, whatever your folders and tags are called.

## What you need

- **A streaming download client** that pretends to be SABnzbd for Radarr/Sonarr and exposes its files as a mounted folder. Two examples are [InfiniDysk](https://github.com/infinidysk) and [nzbdav](https://github.com/nzbdav-dev/nzbdav). WalkerLab doesn't stream anything itself. It just tells Radarr/Sonarr which client to use.
- **A Usenet provider with good retention.** Streams play from the provider every time, so an article that has expired or been taken down stops playing.
- **A fast internet connection.** A 4K remux can need 80–100+ Mbps while it plays.

## Setup

Do this in Radarr, and the same in Sonarr if you want to stream shows.

1. **Set up your streaming client** and mount its files somewhere on the host. Radarr/Sonarr and Plex/Jellyfin all need to see the mount at a path they can read. Follow your client's own docs for this part.
2. **Create a tag named exactly `stream`.** Go to Settings > Tags in Radarr/Sonarr.
3. **Add a root folder with `Stream` or `Streaming` in its path.** An example is `/media/Streaming/Movies`. This is where the streamed links go, so keep it separate from your normal library folders.
4. **Add the streaming client as a download client.** Give it the `stream` tag, and set its priority higher (a lower number) than your normal client. Radarr/Sonarr then send anything tagged `stream` to it, and everything else to your normal downloader.
5. **Add the Streaming folder as a library in Plex or Jellyfin,** for example "Movies (Streaming)". Turn off any jobs that read whole files, like intro/credit detection, thumbnail previews and media analysis, for that library. Otherwise those jobs would stream every file just to scan it.

6. **Turn on streaming in WalkerLab:** switch on the **InfiniDysk** section in Settings. This is the on/off switch for all of WalkerLab's streaming features, even if you use a different streaming client. Once it's on and a server has both the `stream` tag and a Streaming root folder, the Keep/Stream choice appears. If you don't use InfiniDysk, you can leave its URL and key empty and hide the section from your navigation.

## Using it in WalkerLab

- **Adding a movie or show** (Discover, the Movies/TV add screens, and the TV app): pick **Keep (download a copy)** or **Stream (play from Usenet)**. One-tap quick adds ask you which one with a short prompt.
- **Stream picks the best quality for you.** Streaming doesn't use disk space, so a Stream add defaults to your highest-quality profile. You can still change it before adding. Keep adds use your normal profile.
- **Streamed titles are marked.** Lists, detail pages and Discover's Recently Added show a blue **Streaming** badge (a cloud on posters) in place of "Downloaded". File details still show the file's size and quality.

### Tip: a quality profile for streaming

Streaming costs no disk space, so it makes sense to aim high but have a fallback. Make a profile that allows 720p, 1080p, 4K and 4K Remux, with its cutoff set to 4K Remux. Titles with a 4K release then get the best version available. Titles without one still grab 1080p or 720p instead of nothing. WalkerLab picks the profile that reaches the highest quality, and breaks ties by the one with more fallbacks.

If you want the highest bitrate, also clear the maximum and preferred sizes for the 2160p qualities in Radarr (Settings > Quality). Then the largest release of a given quality wins.

Avoid **BR-DISK**. It's a full disc image (`.iso`), and Plex and Jellyfin can't play it as a normal file.

## The InfiniDysk section

If you use InfiniDysk, the section you switched on in step 6 also shows what's streaming now and recent activity, plus health and server details. Enter InfiniDysk's URL and its **admin** API key in Settings. This isn't the SABnzbd-style key you gave Radarr/Sonarr.

## Things to know

- **Folder and tag names matter once it's on.** While streaming is switched on, WalkerLab treats any root folder with a `Stream` or `Streaming` path segment as a streaming folder, and leaves it out of the Keep choices. Don't use these names for anything else. The same goes for a `stream` tag you already use for something else. With streaming switched off, the names don't matter.
- **Old streams can break.** If a release is removed from your provider after you added it, that title won't play any more. Some streaming clients can find a replacement release for you on their own.
- **Changing your mind.** To switch a title between Keep and Stream, change its root folder and tag in Radarr/Sonarr and search again.
