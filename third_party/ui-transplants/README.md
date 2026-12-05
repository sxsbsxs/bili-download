# Direct upstream UI source transplants

These are source files copied into this repository from the named upstream projects at pinned commits. They are preserved in their original language and relative path under each project folder; they are not screenshots, mockups, or re-creations.

| Upstream project | Pinned source revision | License |
|---|---|---|
| [KafuuNeko/BiliDownload (BVD)](https://github.com/KafuuNeko/BiliDownload) | `1394ef677295840e954f1cc8385ef931eaa23fc6` | GPL-3.0 |
| [happycola233/BiliTools](https://github.com/happycola233/BiliTools) | `9137ae1b6a4e1bf5a56fe0dbac2cf898be065185` | GPL-3.0 |
| [10miaomiao/bilimiao2](https://github.com/10miaomiao/bilimiao2) | `d60a9477e7b3a3d1bfe7570e43ab9370803a8a6b` | GPL-3.0 |
| [bggRGjQaUbCoE/PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus) | `217fb54f51f6764176319bbdedab2a7522d75401` | GPL-3.0 |

## Imported modules

- **BVD:** video detail Activity, video card holder, video detail layout, video card include layout, and Compose top bar.
- **BiliTools:** parse/result screen, downloads list screen, and press feedback modifier.
- **bilimiao2:** video detail page/content, video reply content, reply list and reply item, video stats, uploader, multi-part selector, and cover components.
- **PiliPlus:** video detail page, video comments page, and related-video page (Flutter/Dart source).

The source snapshots are kept intact as transplant inputs. The original projects use different application architectures and, in PiliPlus's case, a different UI runtime (Flutter). A source snapshot is not claimed to be a compiled Android integration by itself. Production Kotlin/Android adapters are added separately and must preserve the source project's license notices. The root repository license is GPL-3.0; copies of that license are included in each project directory.
