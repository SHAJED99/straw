# Pixel 8 Pro website checks

2026-12-25 · Android 17 · Straw 0.1.0 (1000) · yt-dlp 2026.12.12

The release app's **Find formats** screen ran over USB ADB with public links, without signing in. A listed format only verifies discovery. Downloads, muxing and playback require separate tests. Site availability can change with the link, network or time.

| Site | Links or public sample IDs | Observed result |
| --- | --- | --- |
| YouTube | PLc3_vxTNmM and 1Pm4MbIwRDw | Complete 676p download on debug and 360p on release, Library playback and full FFmpeg decode |
| Facebook | radiokicksfm/videos/3676516585958356 and maxlayn/posts/10153807558977570 | No public video found on either link |
| Instagram | reel/Chunk8-jurw and p/BQ0eAlwhDrw | Reel returned no formats. Carousel showed three selected videos |
| TikTok | 6748451240264420610 and 6742501081818877190 | First request IP blocked. Second offered 1024p MP4 |
| X | 705235433198714880 and 2077785645645209727 | First redirected to unsupported snpy.tv. Second offered 480p through 2160p |
| Reddit | 90bu6w and 6rrwyj | Both required account authentication |
| Vimeo | player.vimeo.com/video/54469442 and vimeo.com/33951933 | First rejected the TLS client. Second requested login |
| Dailymotion | x2iuewm and x89eyek | First not found. Second offered 288p through 1080p |
| Twitch | clips.twitch.tv/FaintLightGullWholeWheat and videos/6528877 | Clip offered original MP4. VOD offered 226p through 720p and M4A |
| SoundCloud | nasa/first-audio-recording-of-sounds-on-mars and pro-sound-effects/nasaspaces-bbc-historical-9 | First returned 404. Second offered MP3 |
| Direct MP4 | MDN cc0-videos/flower.mp4 | Original MP4 offered |
| Direct WebM | MDN cc0-videos/flower.webm | Saved 554,058 bytes. Library playback and FFmpeg decode passed for VP8 and Vorbis |
| Negative control | example.org | Unsupported URL |

At least one format or multi-video selection was offered on seven of the ten launch sites. The 90% completed-download release criterion remains unverified.

## Reporting a problem

In Settings, open **Report a problem**. Answer the two questions and tap **Next**. Review the preview, then copy it into the support chat or choose an Android share destination. Add what you expected. **GitHub draft** opens a browser with a shortened report. Review it before posting. **Clear history** removes the local event list. The currently selected failed task can still supply its error code until retried or removed.

History stores the last 20 events in the app's private preferences, shared by the main app and share sheet. It includes UTC timestamps, operation, error categories and available app frames. The preview adds app, engine and device information. There is no automatic upload. The separate **Copy error log** action contains more detail including the failing domain. Review it before sharing. OS process kills, native signals and some early startup crashes may leave no record.
