# Alhan AI Singing Studio — ACE-Step Backend (2–4 Minute Full Songs)

## Google Colab Free T4 GPU Runner
Open a new notebook in Google Colab -> `Runtime -> Change runtime type -> T4 GPU`, then run:

```python
# 1. Install ACE-Step + Audio/Web dependencies
!pip install -q git+https://github.com/ace-step/ACE-Step.git
!pip install -q diffusers transformers accelerate soundfile scipy pydub midiutil pretty_midi gradio fastapi uvicorn loguru
!apt-get -qq install -y ffmpeg

# 2. Download or upload backend/app.py, then start the server on port 7860
!wget -q https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64 -O cloudflared
!chmod +x cloudflared
!nohup python app.py --port 7860 > server.log 2>&1 &
!sleep 4 && ./cloudflared tunnel --url http://localhost:7860
```

Copy the public `https://*.trycloudflare.com` URL into the Android app's **محرك Colab** screen.
