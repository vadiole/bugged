# Bugged – clean your links

An Android app that removes tracking tags from links you copy and open. Many links carry a tag that tells sites who shared them and what you tapped. Bugged cuts it off, and the link opens the same page.

<img width="200" alt="Welcome screen" src="store/readme/welcome.webp" /> <img width="200" alt="Home with both cleaners off" src="store/readme/home-off.webp" /> <img width="200" alt="Prompt to turn on cleaning for links you copy" src="store/readme/copy.webp" /> <img width="200" alt="Home with links you copy turned on" src="store/readme/home-copy.webp" />

#### Links you copy

- Copy a link in any app and paste it clean.
- Bugged uses Accessibility to detect links you copy. It only looks at Copy buttons you tap and the text you copy.

#### Links you open

- Tap a link in any app and it opens clean in your browser.
- Set Bugged as your default browser app. It cleans each link you tap and passes it to the browser you picked. It never loads the page itself.

#### Cleaning rules

- Removes tracking tags such as `utm_source`, `fbclid` and `gclid`, and site-specific ones such as YouTube's `si`.
- Unwraps redirect links such as `google.com/url?q=…` to their destination.
- Bugged follows the tracker lists that millions of people use in their browsers: AdGuard, Brave, Firefox, uBlock Origin and Actually Legitimate URL Shortener Tool. It also follows their exceptions, because a broken link is worse than a missed tag.

#### Stays running

- Some phones stop apps that run in the background. Bugged notices when that happens and shows the settings that keep it running on your phone.
- The steps are based on [dontkillmyapp.com](https://dontkillmyapp.com) by Urbandroid Team, licensed under CC BY 4.0.

#### Offline and private

- Works offline. Bugged has no internet access, so nothing leaves your phone.
