package app.mobilkrofon;

interface SpeechEngine extends AutoCloseable {
    String accept(short[] samples, int count, boolean preview);
    String finish();
    @Override void close();
}
