# Family Guard (Android prototype)

Prototype for Android 8.0+ that watches address-bar accessibility nodes in Yandex Browser and Chrome and opens a blocking screen for domains in `app/src/main/assets/blocked_domains.txt`.

## Important limitations
- This is an alpha source project, not a finished or compiled APK.
- The app can download the OISD NSFW domain list from `https://nsfw.oisd.nl/domainswild2` and store it locally. The initial list must be downloaded from the app before filtering is useful.
- Browser address-bar accessibility IDs and behavior must be tested on the exact Yandex Browser and Chrome versions installed on the target phone. If the browser does not expose its address field, the filter will miss navigation.
- It does not inspect page contents, images, video, in-app webviews, or encrypted traffic. It cannot reliably block explicit content hosted on otherwise permitted domains.
- It does not use Android VPNService and therefore can coexist with Happ, but it does not filter network traffic inside the VPN.
- Accessibility services can be stopped by Android/HyperOS battery management or disabled by the device owner.

## Build
Open this directory in Android Studio (JDK 17, Android SDK 35), sync Gradle, then Build > Build APK(s).

## Install/test
1. Install the debug APK.
2. Open Family Guard and enable its Accessibility service in Android Settings.
3. Tap “Обновить базу сайтов для взрослых” to download the OISD NSFW list.
4. Test navigation in Yandex Browser and Chrome, including address bar collapsed/expanded, search result links, redirects, and incognito mode.

Do not treat this prototype as a reliable content-safety product until the browser integration and domain-list coverage have been validated.
