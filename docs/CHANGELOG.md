# Changelog

## 1.1.0

- Add configurable natural mob variants, with summer husks and winter strays at 75% by default.
- Shorten the default autumn leaf transition to one day at each end of the season.
- Show how much of the saved world has been checked during startup and terrain changes.
- Let BlueMap update checked regions while True Seasons scans the rest of the world.
- Show why BlueMap is waiting and when it can submit the next batch.

Existing `visuals.yml` settings keep their current values. Set `transition.opening-days` to `1` to use the new default on an existing server.

## 1.0.0

First stable release.

- Seasonal landscapes with colorful autumn trees and native winter snowfall. No resource pack or client mod required.
- Gradual snow cover and melting, with saved plants restored when their space remains suitable.
- Seasonal BlueMap colors and snow updates that resume after restarts.
- Configurable calendar, manual season controls and progress notifications.
- Small batches of terrain work, shared visual preparation and fewer unnecessary map renders.
- Cleanup to restore temporary changes before removing the plugin.
