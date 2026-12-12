##AddonDowner instructions

The app has one main window that displays a table of all add ons you have added to it.

### First start
The app asks for two things and saves them in `config.json` (next to where you start the app):
1. **Your CurseForge API key.** The curseforge.com website blocks programs, so the app uses the official CurseForge API. You get a free key at https://console.curseforge.com.
2. **Which WoW version you play** (Retail, one of the Classic versions...). The app downloads the files made for that version.

To change them later, close the app and edit `config.json`: `curseforge_api_key`, or set `wow_version_type_id` to 0 to be asked again.

Then fill in the path to your WoW addon dir, e.g. `C:\Program Files (x86)\World of Warcraft\_retail_\Interface\AddOns` (mine on the mac is "/Applications/World of Warcraft/_retail_/Interface/AddOns"), and the WoW launcher in "Run before update" if you want the app to start it.

### Adding an addon from CurseForge
Press "Add". Open the addon on curseforge.com and find **Project ID** in the "About Project" box on the right side of the page.
Paste the Project ID (and the page URL if you like, it's only for your own reference) and press "Add". The addon is installed when the dialog closes.
If the Project ID is in the clipboard when you press "Add" it's filled in for you.

Some addon authors don't allow downloads outside the CurseForge app (Deadly Boss Mods is one). Those show "Manual download" in the table, add them from GitHub instead if they are there (see below).

Addons added with an old curse.com URL show "Needs Project ID": add them again with their Project ID and the old entry is updated.

### Adding an addon from GitHub
Many addons (Deadly Boss Mods, BigWigs, WeakAuras...) publish their zip files as GitHub releases. Press "Add", paste the addon's GitHub page URL, like `https://github.com/DeadlyBossMods/DeadlyBossMods`, leave Project ID empty and press "Add".
The app picks the zip for your WoW version from the newest releases (full releases before pre-releases). It only works for addons that attach zip files to their releases, some (like Details and ElvUI) don't.

### Adding an addon from WoWInterface
Press "Add", paste the addon's WoWInterface page URL, like `https://www.wowinterface.com/downloads/info5108-Clique.html`, leave Project ID empty and press "Add".
A WoWInterface addon has just one file, usually made for all WoW versions, so it's installed whatever WoW version you chose. The add dialog shows when it was last uploaded, check that it's not years old.
Addons added with an old WoWInterface URL (like `.../downloads/download5108-Clique`) are updated this way too.

### Adding ElvUI or Tukui from tukui.org
Press "Add", paste `https://tukui.org/elvui` (or `https://tukui.org/tukui`), leave Project ID empty and press "Add". Those two are the only addons on tukui.org.
One zip covers every WoW version the addon supports. If it doesn't support yours (Tukui doesn't have WoW Forever, for example) it shows "No file for ..." instead of installing.
The old `http://www.tukui.org/dl.php` ElvUI URL works too.

### GitHub limit
Without a login GitHub allows 60 checks an hour, about one per GitHub addon on each update. If you have many GitHub addons, create a token at https://github.com/settings/tokens (no permissions needed) and put it in `github_token` in `config.json`.

### The checkboxes
If "Auto update on launch" is checked the app will direct on start do a check for and do update on all addons in the table.
If "Quit after update" is checked the app will quit itself after all addons are updated.
If "Do run before" is checked the app will start what's in the field "Run before update" direct on start of app, so if wow have something that needs to be downloaded it will do it at the same time as addons will be updated.

### The buttons
"RunBefore" will start what's in "Run before update" (e.g. the WoW launcher), "Update All" will check and update all addons, "Add" adds a new addon and "EditList" shows the addon list as text (see below).

When selecting a addon (or multiple) we have 3 more buttons, "Delete" will remove the addon, "DeleteVersionInfo" will remove meta data for the addon forcing an update on next update, "Update" will update selected addons.

### Same addons on another computer
"EditList" shows your addon list as text, one `name;url;projectId` per line. Copy it, open "EditList" on the other computer, paste it and press "Import".
You can also just copy `addons.json` (keep `config.json` to yourself, it has your API key).

Good luck!
