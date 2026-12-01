# Couchmate – Google Play

Everything to fill in in Play Console, ready to paste. English is the default listing; Swedish is a translation
(Store presence → Store listings → Add translation).

## App details

| Field | Value |
|---|---|
| App name | Couchmate |
| Package | app.couchmate |
| App or game | App |
| Free or paid | Free |
| Category | Video Players & Editors |
| Privacy policy | https://valonia.github.io/couchmate-androidtv/privacy.html |
| Form factor | Android TV only (Release → Advanced settings → Form factors → add Android TV; phones are not supported) |

## Store listing – English (default)

**Short description** (max 80 characters)

> A fast IPTV player for Android TV – live TV with a guide, films and series.

**Full description** (max 4000 characters)

> Couchmate is a fast, remote-friendly IPTV player made for Android TV.
>
> Add your own IPTV provider – Xtream codes (server, username and password) or an M3U playlist – and get live TV with
> a programme guide, films and series in a clean interface built for the remote.
>
> • Live TV with what is on now, a full programme guide and reminders
> • Films and series with posters, descriptions, seasons and episodes
> • Carries on where you left off, and the next episode starts by itself
> • Fast search across all channels, films and series
> • Favourites and history
> • Several playlists, each with its own rows in the menu – turn them on and off as you like
> • Lists are kept on the TV, so they open instantly
> • Available in 13 languages
>
> Have a Couchmate server at home? Switch to server mode and watch together with others, perfectly in sync.
>
> Couchmate provides no content of its own: no channels, films or series are included. You need a subscription with
> an IPTV provider. Only add providers you have the right to use.

## Store listing – Swedish

**Kort beskrivning** (max 80 tecken)

> En snabb IPTV-spelare för Android TV – live-tv med tablå, filmer och serier.

**Fullständig beskrivning**

> Couchmate är en snabb IPTV-spelare gjord för Android TV och fjärrkontrollen.
>
> Lägg till din egen IPTV-leverantör – Xtream codes (server, användarnamn och lösenord) eller en M3U-spellista – och
> få live-tv med programguide, filmer och serier i ett rent gränssnitt byggt för fjärrkontrollen.
>
> • Live-tv med vad som går nu, hela programguiden och påminnelser
> • Filmer och serier med affischer, beskrivningar, säsonger och avsnitt
> • Fortsätter där du slutade, och nästa avsnitt startar av sig själv
> • Snabb sökning bland alla kanaler, filmer och serier
> • Favoriter och historik
> • Flera spellistor, var och en med egna rader i menyn – slå på och av som du vill
> • Listorna sparas på tv:n, så de öppnas direkt
> • Finns på 13 språk
>
> Har du en Couchmate-server hemma? Byt till serverläge och titta tillsammans med andra, helt i synk.
>
> Couchmate har inget eget innehåll: inga kanaler, filmer eller serier ingår. Du behöver ett abonnemang hos en
> IPTV-leverantör. Lägg bara till leverantörer du har rätt att använda.

## Graphics

| Asset | Size | Note |
|---|---|---|
| App icon | 512 × 512 PNG | |
| Feature graphic | 1024 × 500 PNG/JPG | |
| TV banner | 1280 × 720 PNG/JPG | Required for Android TV |
| TV screenshots | 1920 × 1080, at least 1 (up to 8) | Required for Android TV. Show no copyrighted posters or channel logos – use free channels or blurred art. |

## App content (Policy → App content)

**Data safety**

- Does your app collect or share any of the required user data types? **No**
  (Everything is kept on the device and only sent to the provider or server the user enters – Google counts data
  that stays on the device, or goes to a service the user chooses, as not collected by the developer.)
- Is all data encrypted in transit? **No** – many IPTV providers only offer http.
- Do you provide a way for users to request that their data is deleted? **Not applicable** (nothing is collected;
  uninstalling removes everything).

**Ads:** No ads.

**App access:** All functionality needs the user's own IPTV provider. Give the reviewers a way in: either a test
provider (Xtream address, username, password) or say it is a player without content and point to a free public M3U
list, e.g. `https://iptv-org.github.io/iptv/countries/se.m3u` (free channels).

**Content rating (IARC questionnaire):** category "All other app types". Answer *No* to violence, sexuality,
language, controlled substances and gambling. User-generated content / user interaction: *No*. The app plays
content from sources the user adds – say so where the questionnaire asks about streaming of unrated content.

**Target audience:** 18 and over (not designed for children).

**News app:** No. **COVID-19 app:** No. **Government app:** No. **Financial features:** None. **Health:** None.

## Testing before release (personal account)

1. **Internal testing** (Testing → Internal testing): up to 100 testers by email, available within hours, no full
   review. Add Karin here first.
2. **Closed testing** with at least **12 testers** who stay opted in for **14 days** – required for personal
   accounts before *Apply for production* unlocks.
3. **Production** – Android TV apps also go through the TV quality review.

## Building

```
./gradlew bundleRelease -Pplay     → app/build/outputs/bundle/release/app-release.aab
```

The upload key lives in `Documents/couchmate-signing` (never in git). Raise `versionCode` in
`app/build.gradle.kts` for every upload.
