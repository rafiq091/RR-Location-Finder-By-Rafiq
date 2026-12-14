# Privacy Policy — RR Location Finder

**Effective Date:** December 2026  
**Developer:** Rafiq  
**Contact Email:** rafiq.it091@gmail.com  

**RR Location Finder** is an independent mapping, radio-link planning, and coordinate conversion utility developed by Rafiq. This app is not affiliated with, endorsed by, or representing any government or military organization.

## 1. Information We Access & Use

### Location Data (GPS / Network)
- The app requests approximate (`ACCESS_COARSE_LOCATION`) and precise (`ACCESS_FINE_LOCATION`) location permissions **only when you explicitly tap a location button**.
- Location coordinates are processed strictly **on your device** to display your position, calculate link distance and bearing, and compute Grid Reference (GR) and 1:50,000 Map Sheet numbers.
- We do **not** continuously track you in the background, and we do **not** collect, store, or sell your location on developer servers.

### Saved Stations (Local Storage)
- Station names, coordinates, and optional notes you save are stored locally inside your device's private database.
- You can delete individual stations inside the app or remove all saved data at any time by clearing app storage or uninstalling the app.

### Device Sensors
- The compass and spirit level features read your device's magnetometer and accelerometer locally in real time, and optionally use vibration feedback for bearing alignment. No sensor data leaves your device.

## 2. Optional Third-Party Network Services & Anonymous Analytics
Core calculations, coordinate conversion, saved stations, and the compass work offline. When your device is online or you actively use online features, limited requests are made to third-party services:
- **Elevation Lookup (`View Elevation`):** Sends only the selected latitude/longitude points to **Open-Meteo** (with **Open-Elevation** as fallback) to retrieve ground elevation data.
- **Satellite Map (`View in Map`):** Downloads standard map imagery tiles from **Esri World Imagery / ArcGIS Online** for the displayed area.
- **Update Notice (`Check for Update`):** Checks public release metadata on **GitHub Releases** (`rafiq091/RR-Location-Finder`) to notify you when a newer version is available.
- **App Usage Analytics (Google Firebase Analytics):** Records anonymous aggregate statistics such as app installs, active usage sessions, app version, device model, general country/region, and non-personal screen/feature counters. **Your GPS coordinates, Grid References, and saved station names/notes are never sent to Firebase Analytics.**

These third-party providers may receive your IP address as part of standard HTTPS requests according to their own privacy policies.

## 3. Sharing & External Applications
When you tap **Send Location** or **View in Google Map**, the app hands the chosen coordinates to your device's SMS, messaging, or mapping app via standard Android intents. Nothing is sent automatically without your confirmation.

## 4. Advertising
The current version of **RR Location Finder** does **not** display third-party advertisements. If ads (such as Google AdMob) are added in a future release, this Privacy Policy and the Google Play Data Safety section will be updated before publication.

## 5. Children's Privacy
This app is a general-purpose geolocation utility and is not directed to children under 13. We do not knowingly collect personal information from children.

## 6. Changes to This Policy
We may update this Privacy Policy from time to time as new features are added. Any updates will be reflected in this document and inside the app under the **Info (`i`) → Privacy Policy** screen.

## 7. Contact Us
If you have any questions or requests regarding this Privacy Policy, please contact:  
**Email:** rafiq.it091@gmail.com

© 2026 Developed by Rafiq. All Rights Reserved.
