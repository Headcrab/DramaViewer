# Open films · Материалы и лицензии

DramaViewer plays these Creative Commons releases inside the app. **The APK does not contain the films.** An explicit download stores an unmodified copy of the linked file in the app's private directory. Original credits are retained. All poster illustrations in this collection are original vector artwork for DramaViewer, not extracted frames or official artwork.

| Film | Credit and source | License | File size |
| --- | --- | --- | ---: |
| [Caminandes 1: Llama Drama](https://archive.org/details/Caminandes1LlamaDrama) | Pablo Vázquez / Blender Foundation | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | 35,103,580 bytes |
| [Caminandes 2: Gran Dillama](https://archive.org/details/Caminandes2GranDillama) | Pablo Vázquez / Blender Foundation | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | 125,974,946 bytes |
| [Caminandes 3: Llamigos](https://archive.org/details/CaminandesLlamigos) | Pablo Vázquez / Blender Foundation | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | 138,945,811 bytes |
| [Sintel](https://archive.org/details/Sintel) | Blender Foundation / [Durian](https://durian.blender.org/about/) | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | 77,410,288 bytes |
| [Tears of Steel](https://archive.org/details/Tears-of-Steel) | Blender Foundation / [Mango](https://mango.blender.org/about/) | [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/) | 76,119,705 bytes |
| [Big Buck Bunny](https://archive.org/details/BigBuckBunny_328) | Blender Foundation / [Peach](https://peach.blender.org/about/) | [CC BY 3.0 US](https://creativecommons.org/licenses/by/3.0/us/) for this archived copy | 43,315,070 bytes |

The **Об авторе** control shows the film title, creator, archive identifier and license in an in-app dialog. The source pages and license texts are linked in the table above. No endorsement by the creators or streaming providers is implied.

## Integrity and additions

[OpenFilms.java](../app/src/main/java/kz/shortdrama/viewer/OpenFilms.java) pins the actual HTTPS file URLs, byte counts, SHA-256 digests and stable job IDs. The primary address is the Internet Archive serving node published in its item metadata. The fallback is the canonical `/download/` address for the same archive item and filename. The downloader restricts redirects to HTTPS within archive.org, checks exact range boundaries and restarts if a range is ignored. It does not switch hosts in response to authorization failures or rate limits. Downloaded files are not published for playback until length and SHA-256 match.

For any addition, verify both the source and permission to download. Preserve attribution, original credits and the exact license for the corresponding file. Download the complete file, verify it against publisher metadata, compute a fresh SHA-256 and assign a never-reused job ID. Do not derive a download from a provider's free/paid marker, a player URL, a local cache fragment or a temporary token.

[Русский](../README.md) · [English](../README.en.md) · [简体中文](../README.zh-CN.md)
