package com.example.network

object ColabCodeSnippets {
    val colabSetupSnippet = """
# تشغيل استوديو ألحان مجاناً على Google Colab (T4 GPU)
!pip install -q transformers accelerate scipy pydub midiutil pretty_midi gradio fastapi uvicorn
!apt-get -qq install -y ffmpeg

# شغّل خادم app.py (واجهة Gradio العربية + FastAPI للتطبيق)
!wget -q https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64 -O cloudflared
!chmod +x cloudflared
!nohup python app.py --port 7860 > server.log 2>&1 &
!./cloudflared tunnel --url http://localhost:7860
    """.trimIndent()
}
