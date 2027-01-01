package io.music_assistant.client.imageloader

/**
 * Pixel size every artwork is decoded at on color surfaces. Comfortably above kmpalette's internal
 * ~112x112 quantization area, so the extracted palette is identical regardless of how large the
 * artwork is drawn — and large enough that the hero now-playing art stays crisp.
 *
 * It is also the size the client asks the server imageproxy for (KtorServiceClient), so the server
 * can downscale before sending with no visual change (512 is an allowed proxy bucket). In :client
 * because the artwork loader (:composeApp) and the image-proxy URL building share this one value.
 */
const val ARTWORK_DECODE_SIZE = 512
