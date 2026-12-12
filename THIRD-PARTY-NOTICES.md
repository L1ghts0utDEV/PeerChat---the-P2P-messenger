# Third-party software

The PeerChat jar (`peerchat.jar`) includes the libraries below. They keep their own licenses; PeerChat's own code
is under the MIT license (see `LICENSE`).

| Library | Version | License | Project page |
| --- | --- | --- | --- |
| FlatLaf (window look and feel) | 3.4.1 | Apache License 2.0 | https://github.com/JFormDesigns/FlatLaf |
| sqlite-jdbc (database driver, includes SQLite) | 3.44.1.0 | Apache License 2.0 (SQLite itself is in the public domain) | https://github.com/xerial/sqlite-jdbc |
| SLF4J API and no-op binding | 1.7.36 | MIT License | https://www.slf4j.org |
| Comic Neue (the font of the window; four font files in `fonts/` inside the jar) | from the Google Fonts collection | SIL Open Font License 1.1, copy in `fonts/OFL.txt` (also in the jar) | https://github.com/crozynski/comicneue |
| Noto Emoji (the colour emoji pictures, about 500 of them, packed into one image `emoji/noto-64.png` inside the jar) | from the googlefonts/noto-emoji repository, Copyright 2013 Google, Inc. | Apache License 2.0, full text in `emoji/LICENSE-noto-emoji-apache-2.0.txt` (also in the jar) | https://github.com/googlefonts/noto-emoji |

Changes to the Noto Emoji pictures: they were scaled down to 64 x 64 pixels and packed into a single image. Nothing else was changed.

The text of the Apache License 2.0 is at https://www.apache.org/licenses/LICENSE-2.0 and the text of the MIT
License for SLF4J is at https://www.slf4j.org/license.html.
