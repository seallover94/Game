# Real-screenshot evaluation (2026-12-09)

This was the first test of the recogniser on **real** SkyBlock images. Until now it had only
been tested on synthetic scenes.

## Data

- **Source.** The SkyBlock Fandom wiki (CC BY-SA 3.0), gathered with `scripts/collect_wiki_images.py`.
  It downloaded 224 landscape images.
- **Review.** Every image was checked by eye. Map renders, top-down views, building renders,
  menu screenshots and drawings were thrown out. That left **101 in-game screenshots**. The
  labels are in `scripts/wiki_labels.json`.

| Label | Images | What they show |
|---|---|---|
| mining | 76 | Crystal Hollows, Dwarven Mines, Glacite Tunnels, Gold Mine, Deep Caverns |
| idle | 23 | Hub, village, park, barn interiors, dungeon hub, with no activity visible |
| fishing | 2 | Fishing Outpost, a lava fishing setup |
| farming | 0 | The wiki has no in-game crop-field screenshots |

These labels describe the **location**, not a player action. They are wiki promo and location
shots: there's no HUD, no tool in hand and no motion.

## Results

Each image was scored on its own (single frame, no smoothing). To keep the numbers honest, the
images were split in two by a hash of the filename. Weights were tuned and the model was trained
on one half; every number below comes from the half they never saw (41 mining, 13 to 15 non-mining).

| Method | Real mining caught | Non-mining wrongly called mining |
|---|---|---|
| Colour rules, default weights (shipped) | 1 / 41 (2%) | 1 / 15 (7%) |
| Colour rules, tuned to catch the most mining | 21 / 41 (51%) | 5 / 15 (33%) |
| Colour rules, tuned conservatively | 4 / 41 (10%) | 1 / 15 (7%) |
| YOLOv8n-cls scene classifier, trained on the other half (35 mining, 10 idle) | 36 / 41 (88%) | 8 / 13 (62%) |

## What this means

1. **The synthetic 100% did not hold up on real screenshots.** On real caves, the stone and
   darkness cues fire, but they can't tell a stone cave from a stone-paved hub in a single frame.
   Gemstone veins are rarely visible in location shots.
2. **The weights could not be tuned to a good balance.** Catching more mining always meant
   calling hub scenes "mining" too. The shipped defaults are left unchanged on purpose, because
   tuning them on 15 negative images would just trade one error for another.
3. **A trained model already catches far more mining (88%)**, but 10 non-mining training images
   are far too few. It learned "mostly say mining". That model is **not installed**.
4. **The app is now ready for a scene classifier.** Drop a YOLOv8-cls ONNX file whose classes are
   `mining`, `fishing`, `farming` and `idle` into `models/`. It is detected automatically and
   blended into each activity's score (60% weight), so it can also overrule the colour rules when
   they fire on the wrong scene.

## What's needed next

Real gameplay recordings in all four classes, aimed at a few hundred frames each from several
sessions. Fishing, farming and idle matter most, because the wiki can't supply them. With that,
training the four-class classifier is one command:

```
yolo classify train data=<folder with train/ and val/ subfolders per class> model=yolov8n-cls.pt imgsz=224
```

Then export it with `format=onnx` and copy it into `models/`.

## How to reproduce

```
python scripts/collect_wiki_images.py dataset/wiki      # needs network access to the Fandom wiki
# copy images into dataset/wiki/reviewed/<label>/ following scripts/wiki_labels.json
java -jar target/skyblock-vision-1.0.0-all.jar --evaluate dataset/wiki/reviewed
```
