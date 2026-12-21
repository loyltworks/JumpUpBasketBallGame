# Jump Up 3D (Android library)

```kotlin
implementation(project(":JumpUpBasketBallGame"))

JumpUpBasketball.start(context)          // open the game
JumpUpBasketball.bestScore(context)      // saved best score
JumpUpBasketball.createBannerBitmap()    // 1152 x 456 banner
```

| iOS | Android |
|---|---|
| JumpUpBasketballModels.swift | model/JumpUpBasketballModels.kt |
| ViewController: state and physics | engine/JumpUpBasketballEngine.kt |
| ViewController: screen, HUD, overlays | ui/JumpUpBasketballActivity.kt, res/layout/jub_*.xml |
| CALayer court and helper views | view/JumpUpCourtBackgroundView.kt, view/JumpUpCourtSceneView.kt |
| UserDefaults best score | data/JumpUpBasketballPrefs.kt |
| Banner image function | view/JumpUpBasketballBanner.kt |
