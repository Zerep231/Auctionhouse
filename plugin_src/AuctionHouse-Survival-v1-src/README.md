# AuctionHouse Survival v1.0.0

GUI-first auction house plugin for **Paper 1.21.11+** with **vanilla mineral currency**.

## Included
- `/ah` opens browse directly
- click item -> preview + confirm buy
- `/ah sell` -> place item -> choose currency -> choose price -> confirm
- `/ah mine` -> manage your listings
- `/ah claim` and `/claim all`
- `/ah admin` for reload/stats/backup/cleanup/debug
- SQLite / MySQL abstraction
- `messages` under `src/main/resources/lang/`
- `gui.yml` for menu titles and slots
- blacklist and cooldown support

## Build
```bash
mvn clean package
```

## Notes
This source is designed to be easy to edit and extend. It focuses on cleaner UI, one-tap menus, and lower-risk transaction flow.
