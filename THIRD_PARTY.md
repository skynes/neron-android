# Third-party components

This inventory distinguishes source files from dependencies fetched at build
time. It does not grant a license for Neron or certify an APK for distribution.

| Scope | Inputs and review points |
| --- | --- |
| Build | Gradle wrapper scripts and JAR. The source snapshot includes Gradle 8.13's `LICENSE` and `NOTICE` under `gradle/wrapper/`, not a license for the project. Check the [published hashes](https://gradle.org/release-checksums/) before running the wrapper. |
| Community | [App dependencies](app/build.gradle) include AndroidX, Material, Glide, Gson and PowerMenu. Navigation uses AndroidX FragmentManager. No third-party navigation AAR is bundled. |
| Portable only | Firebase and Play Review require a separate review of their terms and data flows. Use your own Google project. |
| Optional network worker | [Go module](native/netbird/go.mod) and [checksums](native/netbird/go.sum). The [NetBird v0.86.1 license](https://github.com/netbirdio/netbird/blob/v0.86.1/LICENSE) identifies exceptions for specific directories. Review the actual linked packages and transitives for each target. No prebuilt AAR is included. |
| Artwork | The public source snapshot uses replacement XML vectors for navigation, errors and the launcher. It excludes store graphics and original raster assets. |

Before shipping any APK, record the commit, variant, toolchain, resolved
dependency graph, checksums and any optional AAR inputs. Collect the applicable
license texts, notices and required sources for that exact build. Start with
`sh ./gradlew :app:dependencies --configuration communityReleaseRuntimeClasspath`
and, for the optional worker, `GOWORK=off python3 build.py go list -deps -mod=readonly .` in
`native/netbird` with the release target's Go environment.

The [standalone build](native/netbird/build.py) adapts the two transport imports
in Pion STUN v3.1.7 `client.go` for NetBird. Retain the [MIT notice](https://github.com/pion/stun/blob/v3.1.7/LICENSE)
when distributing the worker. Local copies: [Pion STUN v3.1.7](native/netbird/licenses/Pion-STUN.txt)
and [NetBird v0.86.1](native/netbird/licenses/NetBird.txt), including its AGPLv3
directory exceptions. These two files do not cover all transitive dependencies.
