# AddonDowner
Small client to help you keep add ons up to date in world of warcraft

I made this client cause there is no curse client for Mac. Orignial I only made a small perl script that used external shell utilities to do this. But I have lately even starting playing on a windows and used Curse client but I really miss my perl script so I tried to make it run on windows but it was to much work with so I made this small java app (probobly more work but much more fun) that I can use on both my machines. It's only I small app to basicly automates manually downloads. 

It free for anyone to use but I don't garantee anything, it's very dependet on the sites that it downloads addons from so if anything change it will be useless. Since 2026 it uses the official CurseForge API, you need a free API key from https://console.curseforge.com and you add addons with their CurseForge "Project ID". It can also install addons from GitHub releases, WoWInterface and Tukui (ElvUI), you add those with their URL (see HELP.md).

Normally it should be a runnable version in artifact subdir, if your on windows you can use the bat file to start the app with. You need to have atleast Java 8 installed before trying the app.

Enjoy
/Johan

### Install
It's not much to install. Download artifact/AddonDowner.bat and artifact/AddonDowner.jar (use the "Raw" button on GitHub foreach file). Run the .bat file from a command shell (to see the console out extra info) or dubbel click it.    
On none windows make your own start file from the same java command that are in the .bat file. (If you need, on my mac I only double click the jar.)    

### Build
The GUI is made with IntelliJ GUI Designer, so either build in IntelliJ or run `ant` (it uses IntelliJ's form compiler, point it to your IntelliJ with `ant -Didea.home=/path/to/intellij`). The jar ends up in `out/AddonDowner.jar`, start it with `java -jar AddonDowner.jar` from the folder where you want `config.json` and `addons.json` to live.

### Versions
+   0.6 alpha - Tukui (ElvUI) as a fourth source
+   0.5 alpha - WoWInterface as a third source
+   0.4 alpha - GitHub releases as a second source
+   0.3 alpha - CurseForge API with your own API key and Project ID, choose WoW version (Retail/Classic...), removed the old meta server
+   0.2 alpha - added simpler adder, has list on server that is update when people is adding there own addon, refactor
+   0.1 alpha - first version with basic functions, simple add only from url, working download and refresh of addon, checking when addons should be downloaded, autoupdate on start, auto quit after update