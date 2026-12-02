LoBBY brand assets
==================

Files
-----
lobby-icon.svg             Original approved silhouette, monochrome/currentColor.
lobby-animated-icon.svg    Transparent icon animation prototype.
lobby-splash.svg           Static 432x900 splash artwork.
lobby-animated-splash.svg  Animated 432x900 splash prototype.

Animation sequence
------------------
0.0s       Two independent endpoint signals begin to appear.
0.3-1.0s   Signals travel inward and arrive at the icon's upper and lower terminals.
0.6-2.15s  The approved silhouette is revealed from top to bottom.
1.45s+     The independent LoBBY wordmark fades into the splash composition.
2.2s+      A very subtle outline pulse provides a finishing accent.

Visual decisions
----------------
- The approved silhouette is reused without redesigning its outline.
- The wordmark remains independent from the icon.
- Dark navy background: #0B1119.
- Mint/teal/green accent gradient: #A3E8B8, #25C7B2, #48D69B.
- Splash tagline: LOCAL FILE SHARING.

Implementation notes
--------------------
These SVGs use native SVG SMIL animation. Browser support is generally good,
but test the animated files in the exact Android/iOS SVG rendering environment.
For native platform launch screens, use lobby-splash.svg as a static reference
or recreate its layout natively; play the animated sequence after the app view
has mounted. The animation is a visual brand sequence, not a real network scan.
