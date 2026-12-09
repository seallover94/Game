# templates/

Optional template images for fixed-appearance indicators, matched with multi-scale normalised
cross-correlation. Layout: `templates/<activity>/<label>.png` (grayscale or colour PNG, cropped
tightly from a real screenshot at your GUI scale), e.g. `templates/fishing/bite_alert.png`.
A matched `fishing/*bite*` template also emits a `BITE_ALERT` event.
