#include <jni.h>
#include <stdio.h>
#include <unistd.h>
#include <lame.h>

// Duplicate Android-owned descriptors so Java retains control of their lifetime.
static FILE *stream_for(int fd, const char *mode) {
    int copy = dup(fd);
    if (copy < 0) return NULL;
    FILE *stream = fdopen(copy, mode);
    if (!stream) close(copy);
    return stream;
}

JNIEXPORT jboolean JNICALL
Java_app_mobilkrofon_AudioFiles_encodeMp3(JNIEnv *env, jclass cls, jint src, jint dest) {
    FILE *in = stream_for(src, "rb");
    FILE *out = stream_for(dest, "wb+");
    lame_t encoder = lame_init();
    jboolean ok = JNI_FALSE;

    if (!in || !out || !encoder) goto done;
    if (lame_set_num_channels(encoder, 1) < 0 ||
        lame_set_mode(encoder, MONO) < 0 ||
        lame_set_in_samplerate(encoder, 16000) < 0 ||
        lame_set_out_samplerate(encoder, 16000) < 0 ||
        lame_set_brate(encoder, 64) < 0 ||
        lame_set_quality(encoder, 3) < 0 ||
        lame_init_params(encoder) < 0) goto done;

    // Android PCM16 and native shorts are both little endian. The LAME buffer
    // must accommodate 1.25 * samples + 7200 bytes, including delayed frames.
    short pcm[4096];
    unsigned char bytes[16384];
    size_t count;
    while ((count = fread(pcm, sizeof(short), 4096, in)) > 0) {
        int n = lame_encode_buffer(encoder, pcm, pcm, (int) count, bytes, sizeof(bytes));
        if (n < 0 || fwrite(bytes, 1, n, out) != (size_t) n) goto done;
    }
    if (ferror(in)) goto done;
    int last = lame_encode_flush(encoder, bytes, sizeof(bytes));
    if (last < 0 || fwrite(bytes, 1, last, out) != (size_t) last) goto done;
    if (fflush(out) != 0) goto done;
    lame_mp3_tags_fid(encoder, out);
    ok = ferror(out) ? JNI_FALSE : JNI_TRUE;
done:
    if (encoder) lame_close(encoder);
    if (in) fclose(in);
    if (out && fclose(out) != 0) ok = JNI_FALSE;
    return ok;
}
