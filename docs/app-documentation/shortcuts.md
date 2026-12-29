# Apple Shortcuts

On iOS, the app gives actions to the Shortcuts app. Use the actions in a shortcut, in a personal automation, or
with Siri. The actions are on iOS only.

## Actions

| Action | Result | Opens the app |
|---|---|---|
| **Play Media** | Plays a media item on a player. | No |
| **Control Playback** | Sends a command to a player: play or pause, play, pause, stop, next track or previous track. | No |
| **Open Page** | Opens Home, Library, Search or Players, and can select a player. | Yes |

Play Media and Control Playback do not open the app. They also run when the app is not open.

## Play Media

| Parameter | Need | Value |
|---|---|---|
| **Media** | Yes | A Music Assistant URI, for example `library://radio/12`, or a play link. |
| **Player** | No | A player from the list. Without a player, the action uses the selected player. |
| **Mode** | No | Play now, Add next and play, Add next, Add next and replace the rest, or Add to queue. The default is Play now. |

To get a play link, select **Copy play link** in the menu of an item page. Refer to
[Copy a Play Link](deep-links.md#copy-a-play-link). Paste the link in the **Media** field.

If the play link has a player, the action uses that player. A player in the **Player** field replaces the player
of the link.

## Control Playback

Select the command and, if necessary, the player. Without a player, the action uses the selected player.

## Open Page

| Parameter | Need | Value |
|---|---|---|
| **Page** | Yes | Home, Library, Search or Players. |
| **Player** | No | A player from the list. Without a player, the selected player does not change. |

If the app does not find the player, the app opens the page and shows a message. Shortcuts does not show an error.

## Siri Phrases

You can say these phrases with no setup:

- "Play or pause Music Assistant"
- "Next track in Music Assistant" or "Skip in Music Assistant"
- "Previous track in Music Assistant"

The phrases use the selected player.

## Behavior

- The app must be signed in to a server.
- The action connects to the server if the connection is not active. It waits up to 10 seconds for the
  connection, and then up to 10 seconds for the player.
- If the action cannot connect, or does not find the player, Shortcuts shows an error. Open Page is different: it only
  opens the app, and the app shows the message.
- The action ends when the app sends the command. It does not wait until the playback starts.
- The built-in player shows as the name of this device. A shortcut keeps it as "this device", so the shortcut
  also works after you install the app again.
- Play Media selects the player in the app, like a play link. Open Page selects it if you set one. Control Playback does not change the selected player.

## Deep Links in Shortcuts

You can also use a deep link with the **Open URLs** action. Refer to [Deep Links](deep-links.md). A deep link
always opens the app, and Shortcuts does not get a result.
