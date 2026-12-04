package com.example.network

object ColabCodeSnippets {
    val colabSetupSnippet = """
# تشغيل محرك ACE-Step (غناء كامل + كلمات + 2-4 دقائق) مجاناً على Google Colab T4 GPU
!pip install -q git+https://github.com/ace-step/ACE-Step.git
!pip install -q diffusers transformers accelerate soundfile scipy pydub midiutil pretty_midi gradio fastapi uvicorn loguru
!apt-get -qq install -y ffmpeg

# شغّل خادم backend/app.py وافتح نفق Cloudflare مجاني للتطبيق
!wget -q https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64 -O cloudflared
!chmod +x cloudflared
!nohup python app.py --port 7860 > server.log 2>&1 &
!sleep 4 && ./cloudflared tunnel --url http://localhost:7860
    """.trimIndent()
}
