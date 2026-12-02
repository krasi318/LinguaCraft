# LinguaCraft

[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20me%20a%20coffee-support-FFDD00?style=for-the-badge&logo=buymeacoffee&logoColor=black)](https://buymeacoffee.com/krasi318)

**Learn a language while you play Minecraft.**

Every block, item and mob shows its name in the language you're learning. The mod remembers every word you meet, and you build your own dictionary by typing the words back. No textbooks, no flashcards: just play.

Works with **every language Minecraft has** (German, Spanish, French, Japanese, Russian, Bulgarian and 100+ more).

![Item tooltip showing "Oak Log" and the German "Eichenstamm"](docs/images/tooltip.png)

---

## What it does

### See the words everywhere
Hover over any item and its name appears in your new language. Look at a block or a mob, and a little panel at the top shows its name in both languages.

![Looking at a pig: Pig / Schwein](docs/images/look-at-panel.png)

### Collect words as you play
Every new thing you see becomes a **new word** in your collection.

![A "New word: Kuh" pop-up](docs/images/new-word.png)

### Your dictionary: press **J**
All your words in one place. Click a word and type its name in the language you're learning to **unlock** it. Stuck? Ask for a **hint** (first the letter count, then the first letter…). You can also write your own notes on any word.

![The dictionary with an unlocked word](docs/images/dictionary.png)

Learning Japanese, Chinese or Korean? You don't need a special keyboard: just **pick the right answer** from 4 options.

![Multiple choice in Japanese](docs/images/multiple-choice.png)

### Quiz in chat
Turn it on and every few minutes the game asks you something like *"What is Cow in German?"*. Press **K** and type your answer. Words you get wrong come back more often; words you know well, less often. It never interrupts a fight or a menu.

![A quiz question in chat](docs/images/quiz.png)

### Practice modes
- **Hide mode:** see only the new language.
- **Reverse mode:** see only your own language, and try to remember the word yourself.
- Hold **H** to peek at the other name.

---

## How to install

1. Install **[Fabric](https://fabricmc.net/use/installer/)** for **Minecraft 26.3**.
2. Download **[Fabric API](https://modrinth.com/mod/fabric-api)** (for 26.3).
3. Download **LinguaCraft** from the **[Releases page](https://github.com/krasi318/LinguaCraft/releases)**.
4. Put both `.jar` files into your `mods` folder (on Windows: press `Win + R`, type `%appdata%\.minecraft\mods`).
5. Start Minecraft with the **Fabric** profile.

**Nice extras (optional):**
- **[Mod Menu](https://modrinth.com/mod/modmenu)** + **[Cloth Config](https://modrinth.com/mod/cloth-config)**: a settings screen for everything.
- **[Jade](https://modrinth.com/mod/jade)**: if you already use Jade, LinguaCraft adds the word to Jade's panel.

LinguaCraft only needs to be on **your** computer. It works in singleplayer and on any server, and the server doesn't need it.

---

## How to use it

**Pick the language you want to learn.** Type this in chat (press Tab to see every language):
```
/lc lang es_es
```
Or use the settings screen: **Mods → LinguaCraft → Configure**, or type `/lc settings`.

![The settings screen](docs/images/settings.png)

Then just play. Hover over items, look around, and press **J** to open your dictionary.

| Key | What it does |
|---|---|
| **J** | Open the dictionary |
| **H** (hold) | Peek at the hidden name (in hide / reverse mode) |
| **K** | Answer the quiz question |

You can change these keys under **Options → Controls → Key Binds → LinguaCraft**.

| Command | What it does |
|---|---|
| `/lc` | Show all commands |
| `/lc lang <code>` | Change the language you're learning |
| `/lc lookup` | Show the name of the item in your hand in both languages |
| `/lc quiz` | Get a quiz question right now |
| `/lc a <word>` | Answer the quiz question |
| `/lc settings` | Open the settings screen (needs Cloth Config) |
| `/lc progress` | Back up, restore or start over with your words |

---

## Questions, bugs and ideas

**I'd love to hear from you!** Found a bug, have an idea for a feature, or want a language to work better? Please **[open an issue](https://github.com/krasi318/LinguaCraft/issues)**. Every report and suggestion helps, and no idea is too small.

When reporting a bug, it helps to include:
- what you did and what happened;
- your Minecraft and LinguaCraft version;
- the log file if the game crashed (`.minecraft/logs/latest.log`).

## Support the project

LinguaCraft is free and always will be. If it helps you learn and you'd like to say thanks, you can buy me a coffee, its highly appriciated :')

**[Buy me a coffee](https://buymeacoffee.com/krasi318)**

Starring the project here on GitHub and telling your friends helps a lot too!

---

## For developers

Built with Fabric for Minecraft 26.3 and Java 25. To build it yourself:

```
git clone https://github.com/krasi318/LinguaCraft.git
cd LinguaCraft
./gradlew build      # the mod jar ends up in build/libs/
./gradlew runClient  # start a test copy of Minecraft with the mod
```


## License

[MIT](LICENSE): free to use, change and share. Made by **Krasi**.
