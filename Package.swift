// swift-tools-version: 5.9
import PackageDescription

// Simulator tests only. Consumers build the full Expo module through CocoaPods.
let package = Package(
  name: "ReactionPopup",
  platforms: [.iOS("15.1")],
  targets: [
    .target(name: "ExpoModulesCore", path: "Tests/Support/ExpoModulesCore"),
    .target(
      name: "ExpoNativeEmojisPopup",
      dependencies: ["ExpoModulesCore"],
      path: "ios",
      exclude: [
        "ExpoNativeEmojisPopup.podspec", "EmojisPopupWrapperModule.swift",
        "ExpoNativeEmojisPopupModule.swift", "ReactionPopupAnchorView.swift",
        "ReactionPopupOverlayPresenter.swift"
      ]
    ),
    .testTarget(
      name: "ReactionPopupTests",
      dependencies: ["ExpoNativeEmojisPopup"]
    )
  ]
)
