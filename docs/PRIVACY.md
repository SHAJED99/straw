# Privacy in Straw

Straw keeps the download queue, settings, Library index and recent diagnostic events on your device. A task can include a source address, title, selected format, destination and cached media metadata. Saved files and subtitles can be visible to other apps with access to their destination. Clearing browser history does not remove them.

## Network connections

Browsing loads the sites you choose and their resources in Android System WebView. Searches go to Google. Media lookups and transfers contact the source and its media providers. For public HLS playlists the engine may reuse the observed browser user agent and the referring site's origin. Straw does not send browser login cookies or authorization headers to its download engine. When you download another kind of file, such as a PDF, Straw fetches it as the browser would: the site that sends the file gets its own cookies, the browser's user agent and the page you came from (other sites get only that page's site). From a private tab it gets no cookies, and no page is named to another site. Update checks and installation downloads contact GitHub. Automatic update preferences are in Settings.

## Browser

Normal tabs use first-party cookies, browser cache and local site storage. The last pages of a normal tab stay in memory for up to 10 minutes, so Back can show them as you left them; clearing history or site data removes them. The browser remembers shortcuts, bookmarks, and up to 100 recent addresses with page titles and the time of each visit. It also stores the small icons that visited sites supply, for at most 200 sites. The download sheet loads a video's preview picture from the address its site returned, never in a private tab. The browser also saves the addresses of open normal pages, including query parameters, to restore them on demand. Clearing history clears the saved session and the stored icons, except those of shortcuts and bookmarks. Clearing site data removes all stored icons. Use the browser menu to clear history or site data separately. Clearing site data can sign you out.

Private tabs use an isolated WebView profile on supported devices. They do not save history or page previews. By default Android blocks screenshots, screen recording and mirroring of private tabs. You can allow them in Settings, and then any app that captures the screen can see your private tabs. On Android 13 and later they stay out of the recent apps picture either way. Private tabs share a session until you close the last private tab. Private mode does not hide your network activity from sites or your network provider. Downloads remain in the queue, Library and destination folder.

## Clipboard and diagnostics

Clipboard detection is optional and runs when Straw opens or resumes. Recent error reports are stored locally. **Report a problem** asks which website it was and what you tapped. You can leave both empty. If you paste a link, only the website's name goes in the report. **Suggest an idea** holds only your words and the Straw version. Review any report or idea before sharing it. **GitHub draft** opens GitHub with the text already in the address, so GitHub receives it then. It becomes public when you post it. Avoid posting private links, account details or screenshots that contain personal information. You can clear reports under **Settings → Report a problem → Next**.
