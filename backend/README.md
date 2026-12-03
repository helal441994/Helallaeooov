# Alhan AI Music Studio — Python + Gradio + Google Colab Backend

## Folder Structure
```text
AlhanStudio/
├── app/                         # Android Kotlin + Jetpack Compose RTL App
│   └── src/main/java/com/example/
│       ├── audio/               # ArabicPromptEnhancer, LocalMusicGenerator (WAV+MIDI), AudioPlayerManager, TrackExporter
│       ├── model/               # PresetCategory, EngineMode, GeneratedTrack
│       ├── network/             # ColabMusicGenClient, ColabCodeSnippets
│       └── ui/                  # StudioViewModel, StudioScreen, HistoryScreen, ColabSetupScreen, WaveformVisualizer
└── backend/                     # 100% Free Python + Gradio + FastAPI MusicGen Server
    ├── requirements.txt
    ├── app.py
    └── README.md
```

## Google Colab T4 GPU Setup Snippet
Run this in a free Google Colab notebook (Runtime -> Change runtime type -> T4 GPU):

```python
!pip install -q transformers accelerate scipy pydub midiutil pretty_midi gradio fastapi uvicorn pyngrok
!apt-get -qq install -y ffmpeg

# Upload backend/app.py to Colab, then start with FastAPI + public tunnel (e.g. cloudflared or ngrok)
!wget -q https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64 -O cloudflared
!chmod +x cloudflared
!nohup python app.py --port 7860 > server.log 2>&1 &
!./cloudflared tunnel --url http://localhost:7860
```
Copy the generated `https://*.trycloudflare.com` URL into the Android app's **محرك Colab** tab to generate real `facebook/musicgen-small` tracks directly on your phone, or open the URL in any browser for the Arabic RTL Gradio interface!
