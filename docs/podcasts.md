# Podcasts

Enable Podcasts during onboarding or in Settings → Podcasts. Home, Library, playlists and My Mix keep music; Podcasts owns shows, episodes and podcast downloads. Search has a Podcasts category when the feature is enabled.

Audio longer than 10 minutes is classified as a podcast by default. Settings → Podcasts can disable this rule or change its threshold. Properties → Edit can explicitly classify an item as a song or podcast; that choice takes priority over the duration rule. The editor stores descriptive metadata in Klang, preserving the original local file and source catalog. Artwork can come from an image file or HTTPS URL.

Podcast audio and video imports and downloads live in Klang’s device folder under `Android/data/io.github.lynlioss.klang/files/Podcasts/Klang`. Original device files remain in place. The app can import audio and video with Android’s document picker, without requesting access to the whole video library.

Each episode has its own durable listening bookmark, saved by the playback service even when Klang’s UI is closed. Selecting music preserves these bookmarks. Continue listening offers the next unfinished episode once the previous episode reaches 95%. Playback uses 15-second rewind, 30-second forward, playback speed and the sleep timer. The video player supports fullscreen, picture in picture and an optional background that follows the current video frame.

Sync 1.4 adds the `catalog.podcasts` capability and the `show` and `episode` catalog kinds. Spotify supplies show and episode metadata. Sync matches full episodes on YouTube using title, show and duration, and uses an accessible progressive MP4 with both audio and video, up to 720p, falling back to audio when video is unavailable. It refuses unmatched episodes and clips. Individual episode downloads and full-show downloads use the existing durable host download queue, and save video in the podcast folder. Availability depends on a matching accessible YouTube recording and the service’s account and region restrictions. Signed playback URLs stay in memory.

Local tests cover duration classification, explicit overrides, independent bookmarks, completion handoffs, podcast catalog encoding and recording matching. GitHub CI runs the Android onboarding interaction and a generated local video fixture against the real Media3 service and video surface. No emulator is needed on the development machine.
