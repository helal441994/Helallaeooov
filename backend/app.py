"""
استوديو ألحان - Alhan AI Music & Song Generator Backend
100% Free, Zero Paid APIs:
- Primary Engine: Meta's facebook/musicgen-small via Hugging Face Transformers
- Fallback Engine (CPU / Low VRAM): midiutil + pretty_midi + SciPy WAV Synthesis
- Web UI: Gradio with full Arabic RTL styling
- REST API: FastAPI (/api/health, /api/generate) mounted for Android / external clients
"""

import argparse
import base64
import gc
import hashlib
import os
import tempfile
import time
from datetime import datetime
from typing import Dict, List, Optional, Tuple

import gradio as gr
import numpy as np
import scipy.io.wavfile as wavfile
import torch
import uvicorn
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from midiutil import MIDIFile
from pydantic import BaseModel

# Optional pydub for MP3 conversion (requires ffmpeg installed on system/Colab)
try:
    from pydub import AudioSegment

    HAS_PYDUB = True
except ImportError:
    HAS_PYDUB = False

try:
    import pretty_midi

    HAS_PRETTY_MIDI = True
except ImportError:
    HAS_PRETTY_MIDI = False

from transformers import AutoProcessor, MusicgenForConditionalGeneration

# ---------------------------------------------------------------------------
# Configuration & Output Directory
# ---------------------------------------------------------------------------
OUTPUT_DIR = os.path.join(tempfile.gettempdir(), "alhan_studio_outputs")
os.makedirs(OUTPUT_DIR, exist_ok=True)

MODEL_ID = "facebook/musicgen-small"

# Global lazy-loaded model state
_model = None
_processor = None
_device = "cuda" if torch.cuda.is_available() else "cpu"

# ---------------------------------------------------------------------------
# Presets & Arabic-to-English Musical Prompt Enhancer
# ---------------------------------------------------------------------------
PRESETS: Dict[str, Dict] = {
    "عود شرقي (Oriental Oud)": {
        "id": "oriental_oud",
        "arabic_sample": "موسيقى عود شرقي أصيل على مقام الحجاز مع إيقاع رق وطبلة هادئة وأجواء ليلية دافئة",
        "english_tags": (
            "Traditional Arabic Oud solo, expressive Hijaz maqam melody, "
            "warm acoustic wood resonance, soft riq and darbuka percussion, "
            "nocturnal Middle Eastern ambience, studio quality"
        ),
        "bpm": 84,
        "root_midi": 50,
        "scale": [0, 1, 4, 5, 7, 8, 10, 12],
        "gm_program": 24,
    },
    "لو فاي هادئ (Lo-Fi Chill)": {
        "id": "lofi_chill",
        "arabic_sample": "موسيقى لو فاي هادئة للدراسة مع بيانو كهربائي دافئ وصوت أسطوانة فينيل ناعم وإيقاع بطيء",
        "english_tags": (
            "Chill Lo-Fi hip hop beat, warm dusty Rhodes electric piano chords, "
            "subtle vinyl crackle, mellow boom bap drums, relaxing study vibe, tape saturation"
        ),
        "bpm": 76,
        "root_midi": 60,
        "scale": [0, 3, 5, 7, 10, 12],
        "gm_program": 4,
    },
    "ملحمي سينمائي (Epic Cinematic)": {
        "id": "epic_cinematic",
        "arabic_sample": "موسيقى أوركسترالية ملحمية حماسية مع وتريات عميقة ونحاسيات قوية وطبول تايكو سينمائية",
        "english_tags": (
            "Epic cinematic orchestral soundtrack, soaring dramatic strings, "
            "deep brass horns, thundering taiko drums, heroic emotional crescendo"
        ),
        "bpm": 110,
        "root_midi": 48,
        "scale": [0, 2, 3, 5, 7, 8, 10, 12],
        "gm_program": 48,
    },
    "سينثويف ريترو (Synthwave)": {
        "id": "synthwave",
        "arabic_sample": "موسيقى سينثويف إلكترونية بطابع الثمانينات مع سينثسايزر تماثلي نابض وباص إلكتروني قوي",
        "english_tags": (
            "80s retro synthwave, analog Juno synthesizer arpeggios, "
            "driving synth bassline, gated reverb snare drums, neon night drive atmosphere"
        ),
        "bpm": 118,
        "root_midi": 57,
        "scale": [0, 2, 3, 5, 7, 9, 10, 12],
        "gm_program": 81,
    },
    "أكوستيك دافئ (Acoustic)": {
        "id": "acoustic",
        "arabic_sample": "مقطوعة جيتار أكوستيك هادئة ودافئة مع عزف أصابع ناعم وخلفية صوتية مريحة",
        "english_tags": (
            "Warm fingerpicked acoustic guitar melody, gentle folk chords, "
            "intimate studio room reverb, soft ambient pad, peaceful morning mood"
        ),
        "bpm": 92,
        "root_midi": 55,
        "scale": [0, 2, 4, 7, 9, 12],
        "gm_program": 25,
    },
}

PRESET_BY_ID = {v["id"]: k for k, v in PRESETS.items()}

ARABIC_TO_ENGLISH_MAP: List[Tuple[str, str]] = [
    ("عود", "authentic Arabic Oud solo"),
    ("ناي", "breathy Ney flute"),
    ("قانون", "shimmering Qanun zither"),
    ("كمان", "expressive solo violin"),
    ("وتريات", "lush orchestral string section"),
    ("بيانو كهربائي", "warm Rhodes electric piano"),
    ("بيانو", "warm acoustic grand piano"),
    ("جيتار", "fingerpicked acoustic guitar"),
    ("طبلة", "darbuka hand percussion"),
    ("رق", "traditional riq tambourine"),
    ("طبول", "deep cinematic drums"),
    ("إيقاع", "groovy rhythmic beat"),
    ("ايقاع", "groovy rhythmic beat"),
    ("سينث", "analog Juno synthesizer"),
    ("باص", "warm deep bassline"),
    ("أوركسترا", "full symphonic orchestra"),
    ("اوركسترا", "full symphonic orchestra"),
    ("نحاسيات", "dramatic brass horns"),
    ("حزين", "melancholic emotional minor key"),
    ("شجن", "nostalgic soulful yearning"),
    ("هادئ", "calm peaceful ambient"),
    ("مريح", "relaxing soothing atmosphere"),
    ("استرخاء", "deep relaxation chillout"),
    ("دراسة", "focused study background"),
    ("حماسي", "energetic uplifting driving"),
    ("ملحمي", "epic heroic dramatic"),
    ("سعيد", "bright joyful uplifting"),
    ("رومانسي", "romantic tender intimate"),
    ("غامض", "mysterious dark atmospheric"),
    ("ليلي", "nocturnal midnight mood"),
    ("ليلية", "nocturnal midnight mood"),
    ("دافئ", "warm analog saturation"),
    ("فينيل", "subtle lo-fi vinyl crackle"),
    ("شرقي", "Middle Eastern Arabic maqam"),
    ("حجاز", "Hijaz maqam microtonal flavor"),
    ("لو فاي", "lo-fi hip hop chill beat"),
    ("سينمائي", "cinematic film score"),
    ("سينثويف", "80s retro synthwave"),
    ("إلكتروني", "modern electronic production"),
    ("أكوستيك", "unplugged acoustic studio"),
    ("بطيء", "slow laid-back tempo"),
    ("بطيئة", "slow laid-back tempo"),
    ("سريع", "fast energetic tempo"),
]


def enhance_arabic_prompt(arabic_prompt: str, preset_name: str) -> Tuple[str, int]:
    """Translate/enhance Arabic musical prompt into optimized English MusicGen tags."""
    preset = PRESETS.get(preset_name, list(PRESETS.values())[0])
    cleaned = (arabic_prompt or "").strip()

    matched_tags = []
    for ar_kw, en_tag in ARABIC_TO_ENGLISH_MAP:
        if ar_kw in cleaned and en_tag not in matched_tags:
            matched_tags.append(en_tag)

    bpm = preset["bpm"]
    if "بطي" in cleaned:
        bpm = max(60, bpm - 16)
    elif "سريع" in cleaned or "حماس" in cleaned:
        bpm = min(145, bpm + 18)

    if matched_tags:
        english_prompt = f"{', '.join(matched_tags)}, {preset['english_tags']}, {bpm} BPM, high fidelity"
    elif cleaned and any(ord(c) < 128 for c in cleaned) and not any("\u0600" <= c <= "\u06FF" for c in cleaned):
        english_prompt = f"{cleaned}, {preset['english_tags']}, {bpm} BPM"
    else:
        english_prompt = f"{preset['english_tags']}, {bpm} BPM, high fidelity"

    return english_prompt, bpm


# ---------------------------------------------------------------------------
# Model Loader with Low-VRAM Protection
# ---------------------------------------------------------------------------
def load_musicgen_model():
    global _model, _processor, _device
    if _model is not None and _processor is not None:
        return _model, _processor

    _device = "cuda" if torch.cuda.is_available() else "cpu"
    dtype = torch.float16 if _device == "cuda" else torch.float32

    _processor = AutoProcessor.from_pretrained(MODEL_ID)
    _model = MusicgenForConditionalGeneration.from_pretrained(
        MODEL_ID,
        torch_dtype=dtype,
    ).to(_device)
    _model.eval()
    return _model, _processor


def free_vram():
    gc.collect()
    if torch.cuda.is_available():
        torch.cuda.empty_cache()


# ---------------------------------------------------------------------------
# Audio Export Helpers (.wav, .mp3, .mid)
# ---------------------------------------------------------------------------
def export_mp3_from_wav(wav_path: str, mp3_path: str) -> Optional[str]:
    if not HAS_PYDUB:
        return None
    try:
        audio = AudioSegment.from_wav(wav_path)
        audio.export(mp3_path, format="mp3", bitrate="192k")
        return mp3_path
    except Exception:
        return None


def generate_midi_and_fallback_wav(
    prompt: str,
    preset_name: str,
    duration_sec: int,
    bpm: int,
    wav_path: str,
    midi_path: str,
    render_wav: bool = True,
) -> Tuple[Optional[str], str]:
    """
    Generates a multi-track Standard MIDI file via midiutil (and optional SciPy polyphonic WAV
    fallback if GPU MusicGen is unavailable or fails due to low VRAM).
    """
    preset = PRESETS.get(preset_name, list(PRESETS.values())[0])
    scale = preset["scale"]
    root = preset["root_midi"]
    program = preset["gm_program"]

    seed = int(hashlib.sha256(f"{prompt}_{preset_name}_{duration_sec}".encode()).hexdigest(), 16) % (2**32)
    rng = np.random.default_rng(seed)

    midi = MIDIFile(3)  # Track 0: Melody, Track 1: Chords, Track 2: Bass
    for t in range(3):
        midi.addTempo(t, 0, bpm)
    midi.addProgramChange(0, 0, 0, program)
    midi.addProgramChange(1, 1, 0, 89)
    midi.addProgramChange(2, 2, 0, 33)

    total_beats = max(8, int((duration_sec / 60.0) * bpm))
    step_beats = 0.5
    total_steps = int(total_beats / step_beats)

    sample_rate = 22050
    mix = np.zeros(sample_rate * duration_sec, dtype=np.float64) if render_wav else None

    degree = 0
    for step in range(total_steps):
        beat_time = step * step_beats
        sec_time = (beat_time / bpm) * 60.0
        if sec_time >= duration_sec:
            break

        # Chords & bass every 2 beats
        if step % 4 == 0:
            chord_deg = (step // 4) % len(scale)
            c_notes = [
                root + scale[chord_deg % len(scale)],
                root + scale[(chord_deg + 2) % len(scale)],
                root + scale[(chord_deg + 4) % len(scale)],
            ]
            for cn in c_notes:
                midi.addNote(1, 1, int(cn), beat_time, 1.9, 68)
                if mix is not None:
                    _synth_note(mix, sample_rate, cn, sec_time, min(1.8, duration_sec - sec_time), 0.12)
            bass_n = root - 12 + scale[chord_deg % len(scale)]
            midi.addNote(2, 2, int(bass_n), beat_time, 1.9, 92)
            if mix is not None:
                _synth_note(mix, sample_rate, bass_n, sec_time, min(1.8, duration_sec - sec_time), 0.22)

        # Melody note
        if step == 0 or rng.random() < 0.78:
            degree = int(np.clip(degree + rng.choice([-2, -1, 0, 1, 2]), 0, len(scale) * 2 - 2))
            note_midi = root + 12 + (degree // len(scale)) * 12 + scale[degree % len(scale)]
            note_beats = 1.0 if rng.random() < 0.35 else 0.5
            midi.addNote(0, 0, int(note_midi), beat_time, note_beats * 0.9, 104)
            if mix is not None:
                dur_s = min((note_beats / bpm) * 60.0, duration_sec - sec_time)
                _synth_note(mix, sample_rate, note_midi, sec_time, dur_s, 0.30)

    with open(midi_path, "wb") as f:
        midi.writeFile(f)

    if mix is not None:
        # Optional pretty_midi polish validation
        if HAS_PRETTY_MIDI:
            try:
                _ = pretty_midi.PrettyMIDI(midi_path)
            except Exception:
                pass
        peak = np.max(np.abs(mix)) or 1.0
        pcm = np.int16((mix / peak) * 0.85 * 32767)
        wavfile.write(wav_path, sample_rate, pcm)
        return wav_path, midi_path

    return None, midi_path


def _synth_note(buffer: np.ndarray, sr: int, midi_note: int, start_sec: float, dur_sec: float, amp: float):
    if dur_sec <= 0.02:
        return
    start_idx = max(0, int(start_sec * sr))
    count = min(len(buffer) - start_idx, int(dur_sec * sr))
    if count <= 0:
        return
    freq = 440.0 * (2.0 ** ((midi_note - 69) / 12.0))
    t = np.arange(count) / sr
    env = np.minimum(1.0, t / 0.012) * np.exp(-t * 2.4)
    wave = (np.sin(2 * np.pi * freq * t) + 0.35 * np.sin(4 * np.pi * freq * t)) * env * amp
    buffer[start_idx : start_idx + count] += wave


# ---------------------------------------------------------------------------
# Core Generation Pipeline (MusicGen GPU + Automatic CPU/MIDI Fallback)
# ---------------------------------------------------------------------------
def generate_music_pipeline(
    arabic_prompt: str,
    preset_name: str,
    duration_seconds: int,
    force_midi_fallback: bool = False,
) -> Dict:
    english_prompt, bpm = enhance_arabic_prompt(arabic_prompt, preset_name)
    timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    base_name = f"alhan_{timestamp}"
    wav_path = os.path.join(OUTPUT_DIR, f"{base_name}.wav")
    mp3_path = os.path.join(OUTPUT_DIR, f"{base_name}.mp3")
    midi_path = os.path.join(OUTPUT_DIR, f"{base_name}.mid")

    used_fallback = False
    engine_label = "MusicGen-Small (GPU)"

    # Always generate accompanying MIDI track with midiutil
    generate_midi_and_fallback_wav(
        prompt=english_prompt,
        preset_name=preset_name,
        duration_sec=duration_seconds,
        bpm=bpm,
        wav_path=wav_path,
        midi_path=midi_path,
        render_wav=False,
    )

    if not force_midi_fallback and torch.cuda.is_available():
        try:
            model, processor = load_musicgen_model()
            # MusicGen produces ~50 tokens per second of audio
            max_new_tokens = int(duration_seconds * 50)
            inputs = processor(
                text=[english_prompt],
                padding=True,
                return_tensors="pt",
            ).to(_device)

            with torch.inference_mode():
                audio_values = model.generate(**inputs, max_new_tokens=max_new_tokens)

            sampling_rate = model.config.audio_encoder.sampling_rate
            audio_np = audio_values[0, 0].cpu().float().numpy()
            peak = np.max(np.abs(audio_np)) or 1.0
            pcm = np.int16((audio_np / peak) * 0.92 * 32767)
            wavfile.write(wav_path, sampling_rate, pcm)
            engine_label = f"MusicGen-Small ({torch.cuda.get_device_name(0)})"
            free_vram()
        except RuntimeError as oom_err:
            free_vram()
            used_fallback = True
            engine_label = f"MIDI + Synth Fallback (Low VRAM: {str(oom_err)[:40]})"
            generate_midi_and_fallback_wav(
                prompt=english_prompt,
                preset_name=preset_name,
                duration_sec=duration_seconds,
                bpm=bpm,
                wav_path=wav_path,
                midi_path=midi_path,
                render_wav=True,
            )
    else:
        used_fallback = True
        engine_label = "MIDI + Synth Fallback (CPU Mode)"
        generate_midi_and_fallback_wav(
            prompt=english_prompt,
            preset_name=preset_name,
            duration_sec=duration_seconds,
            bpm=bpm,
            wav_path=wav_path,
            midi_path=midi_path,
            render_wav=True,
        )

    final_mp3 = export_mp3_from_wav(wav_path, mp3_path)

    return {
        "wav_path": wav_path,
        "mp3_path": final_mp3,
        "midi_path": midi_path,
        "english_prompt": english_prompt,
        "bpm": bpm,
        "engine_label": engine_label,
        "used_fallback": used_fallback,
        "created_at": datetime.now().strftime("%H:%M:%S"),
    }


# ---------------------------------------------------------------------------
# FastAPI App (for Android App & External REST Integration)
# ---------------------------------------------------------------------------
fastapi_app = FastAPI(title="Alhan AI Music Studio API", version="1.0.0")
fastapi_app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


class GenerateRequest(BaseModel):
    arabic_prompt: str = ""
    english_prompt: Optional[str] = None
    preset: str = "oriental_oud"
    duration: int = 12


@fastapi_app.get("/api/health")
def health_check():
    gpu_name = torch.cuda.get_device_name(0) if torch.cuda.is_available() else "CPU Only (MIDI Fallback Ready)"
    return {
        "status": "ok",
        "engine": MODEL_ID,
        "device": gpu_name,
        "cuda_available": torch.cuda.is_available(),
    }


@fastapi_app.post("/api/generate")
def api_generate(req: GenerateRequest):
    preset_label = PRESET_BY_ID.get(req.preset, list(PRESETS.keys())[0])
    prompt_text = req.arabic_prompt or req.english_prompt or PRESETS[preset_label]["arabic_sample"]
    duration = max(5, min(30, req.duration))

    try:
        res = generate_music_pipeline(
            arabic_prompt=prompt_text,
            preset_name=preset_label,
            duration_seconds=duration,
        )
        with open(res["wav_path"], "rb") as wf:
            wav_b64 = base64.b64encode(wf.read()).decode("utf-8")

        mp3_b64 = ""
        if res["mp3_path"] and os.path.exists(res["mp3_path"]):
            with open(res["mp3_path"], "rb") as mf:
                mp3_b64 = base64.b64encode(mf.read()).decode("utf-8")

        midi_b64 = ""
        if res["midi_path"] and os.path.exists(res["midi_path"]):
            with open(res["midi_path"], "rb") as mdf:
                midi_b64 = base64.b64encode(mdf.read()).decode("utf-8")

        return {
            "wav_base64": wav_b64,
            "mp3_base64": mp3_b64,
            "midi_base64": midi_b64,
            "english_prompt": res["english_prompt"],
            "engine_label": res["engine_label"],
            "bpm": res["bpm"],
        }
    except Exception as exc:
        raise HTTPException(status_code=500, detail=str(exc))


# ---------------------------------------------------------------------------
# Gradio Arabic RTL Web Interface
# ---------------------------------------------------------------------------
RTL_CSS = """
.gradio-container {
    direction: rtl !important;
    text-align: right !important;
    font-family: 'Cairo', 'Tajawal', sans-serif !important;
    background: #0a0d14 !important;
    color: #f4f6fa !important;
}
textarea, input, select {
    direction: rtl !important;
    text-align: right !important;
}
.english-box textarea {
    direction: ltr !important;
    text-align: left !important;
    font-family: monospace !important;
}
"""


def on_preset_selected(preset_name: str):
    preset = PRESETS.get(preset_name, list(PRESETS.values())[0])
    en, _ = enhance_arabic_prompt(preset["arabic_sample"], preset_name)
    return preset["arabic_sample"], en


def on_prompt_change(arabic_text: str, preset_name: str):
    en, _ = enhance_arabic_prompt(arabic_text, preset_name)
    return en


def gradio_generate(
    arabic_prompt: str,
    preset_name: str,
    duration_sec: int,
    force_fallback: bool,
    history_rows: List[List[str]],
):
    res = generate_music_pipeline(
        arabic_prompt=arabic_prompt,
        preset_name=preset_name,
        duration_seconds=int(duration_sec),
        force_midi_fallback=force_fallback,
    )
    status_text = (
        f"تم التوليد بنجاح عبر: **{res['engine_label']}** | السرعة: `{res['bpm']} BPM` | المدة: `{duration_sec} ثانية`"
    )
    new_row = [
        res["created_at"],
        preset_name,
        f"{duration_sec} ث",
        res["engine_label"],
        arabic_prompt[:60],
    ]
    updated_history = [new_row] + (history_rows or [])
    return (
        res["wav_path"],
        res["wav_path"],
        res["mp3_path"],
        res["midi_path"],
        res["english_prompt"],
        status_text,
        updated_history,
    )


def build_gradio_ui() -> gr.Blocks:
    with gr.Blocks(css=RTL_CSS, title="استوديو ألحان - توليد الموسيقى بالذكاء الاصطناعي") as demo:
        history_state = gr.State([])

        gr.Markdown(
            """
            # استوديو ألحان — مولّد الموسيقى بالذكاء الاصطناعي (مجاني 100%)
            يعمل محلياً أو عبر **Google Colab T4 GPU** باستخدام نموذج **Meta MusicGen-Small** بدون أي مفاتيح API مدفوعة، مع وضع بديل تلقائي بصيغة **MIDI** عند عدم توفر بطاقة رسوميات.
            """
        )

        with gr.Row():
            with gr.Column(scale=2):
                preset_dropdown = gr.Dropdown(
                    choices=list(PRESETS.keys()),
                    value=list(PRESETS.keys())[0],
                    label="اختر القالب والمزاج الموسيقي",
                )
                arabic_prompt_box = gr.Textbox(
                    label="صف المقطوعة الموسيقية بالعربية",
                    placeholder="مثال: موسيقى عود شرقي حزينة وهادئة مع إيقاع بطيء وأجواء ليلية...",
                    value=list(PRESETS.values())[0]["arabic_sample"],
                    lines=3,
                )
                english_tags_box = gr.Textbox(
                    label="الوسوم الموسيقية المحسّنة لنموذج MusicGen (تلقائي)",
                    value=list(PRESETS.values())[0]["english_tags"],
                    lines=2,
                    elem_classes=["english-box"],
                )
                duration_slider = gr.Slider(
                    minimum=5,
                    maximum=30,
                    step=1,
                    value=12,
                    label="مدة المقطوعة (بالثواني)",
                )
                fallback_checkbox = gr.Checkbox(
                    label="تفعيل وضع المعالج CPU / MIDI البديل (بدون GPU)",
                    value=not torch.cuda.is_available(),
                )
                generate_btn = gr.Button("توليد المقطوعة الآن", variant="primary")

            with gr.Column(scale=2):
                status_md = gr.Markdown("جاهز للتأليف الموسيقي.")
                audio_player = gr.Audio(label="مشغّل المقطوعة الصوتية", type="filepath")
                with gr.Row():
                    wav_download = gr.File(label="تنزيل WAV")
                    mp3_download = gr.File(label="تنزيل MP3")
                    midi_download = gr.File(label="تنزيل MIDI")

        gr.Markdown("### سجل المقطوعات في الجلسة الحالية")
        history_table = gr.Dataframe(
            headers=["الوقت", "القالب", "المدة", "المحرك", "الوصف"],
            datatype=["str", "str", "str", "str", "str"],
            interactive=False,
        )

        preset_dropdown.change(
            fn=on_preset_selected,
            inputs=[preset_dropdown],
            outputs=[arabic_prompt_box, english_tags_box],
        )
        arabic_prompt_box.change(
            fn=on_prompt_change,
            inputs=[arabic_prompt_box, preset_dropdown],
            outputs=[english_tags_box],
        )
        generate_btn.click(
            fn=gradio_generate,
            inputs=[arabic_prompt_box, preset_dropdown, duration_slider, fallback_checkbox, history_state],
            outputs=[
                audio_player,
                wav_download,
                mp3_download,
                midi_download,
                english_tags_box,
                status_md,
                history_table,
            ],
        )

    return demo


gradio_demo = build_gradio_ui()
app = gr.mount_gradio_app(fastapi_app, gradio_demo, path="/")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=7860)
    parser.add_argument("--share", action="store_true", help="Create public Gradio live URL (ideal for Google Colab)")
    args = parser.parse_args()

    if args.share:
        gradio_demo.launch(server_name=args.host, server_port=args.port, share=True)
    else:
        uvicorn.run(app, host=args.host, port=args.port)
