# Discover

The **Discover** page shows the rows of the **Discover** view of Music Assistant. The rows come from your Music Assistant server. The page also shows a **Shortcuts** row if you have shortcuts in the Music Assistant web app.

The app has its own [Players Pager](players-pager.md) to control your Music Assistant players.

## Refreshing Discover

Tap the **refresh icon** in the top right corner to load the rows again from your server.

![Home tab](screenshots/home/home.jpeg)

## Customizing Discover

1. Tap the **pencil icon** in the top right corner.
2. Turn off the switch of each row that you want to hide.
3. Drag a row by its handle to move it.
4. Tap the **done icon** to save the changes.

At least one row must stay visible. The app saves the changes on this device only.

![Customize Home](screenshots/home/customize-home.jpeg)

## Rows of tracks, episodes and radio stations

A row that holds only tracks, podcast episodes or radio stations shows its items as a list. Each column of the row holds two items. Other rows show one line of tiles.

## Interacting with Items

The **Tap & play** settings of your server decide what a tap on an item does. An admin changes these settings in the web app, under **Settings** → **Players** → **Tap & play**. The settings apply to all apps that connect to the server.

- A tap on a track, a podcast episode or a radio station plays it. If the settings say so, the tap opens its [item details page](item-details.md) instead.
- A tap on an album, an artist, a playlist or a genre opens its item details page. If the settings say so, the tap plays it instead. The long-press menu then has **Open** to open the page.
- A tap on another item opens its item details page. A tap on an input source or a sound plays it.

When a tap plays an item, the server uses its default queue option for the item type. With a server before version 2.11, the app does not follow these settings and always uses the behavior above.

Long-press an item to open a menu with more actions. The actions in the menu change with the item type.

![Menu](screenshots/home/context-menu.jpeg)
