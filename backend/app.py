"""
استوديو ألحان - Alhan AI Full-Song & Vocal Generator Backend (ACE-Step Edition)
100% Free, Zero Paid APIs:
- Primary Engine: ACE-Step/ACE-Step-v1-3.5B (Vocals + Lyrics + Full Musical Accompaniment)
- Long-Form Support (120s - 240s+): Multi-section structural generation (Verse -> Chorus -> Verse 2 -> Bridge -> Outro)
  with equal-power cosine crossfade audio stitching and VRAM cleanup between sections.
- Safe Fallback: CPU / Low-Resource multi-section vocal-formant + MIDI/WAV synthesis (midiutil + SciPy).
- REST API: FastAPI (/health, /generate-song, /generate-song/start, /generate-song/status/{id}, /generate-song/result/{id}, /download/{file})
- Web UI: Gradio with full Arabic RTL styling mounted at /
"""

import argparse
import base64
import gc
import hashlib
import inspect
import os
import re
import tempfile
import threading
import uuid
from datetime import datetime
from typing import Any, Dict, List, Optional, Tuple

import gradio as gr
import numpy as np
import scipy.io.wavfile as wavfile
import torch
import uvicorn
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse
from midiutil import MIDIFile
from pydantic import BaseModel

try:
    import soundfile as sf

    HAS_SOUNDFILE = True
except ImportError:
    HAS_SOUNDFILE = False

try:
    from pydub import AudioSegment

    HAS_PYDUB = True
except ImportError:
    HAS_PYDUB = False

# ---------------------------------------------------------------------------
# Configuration & Global State
# ---------------------------------------------------------------------------
OUTPUT_DIR = os.path.join(tempfile.gettempdir(), "alhan_acestep_outputs")
os.makedirs(OUTPUT_DIR, exist_ok=True)

MODEL_ID = "ACE-Step/ACE-Step-v1-3.5B"
SAMPLE_RATE_FALLBACK = 44100

_ace_pipeline: Any = None
_ace_backend_kind: str = "none"  # "acestep_repo" | "diffusers" | "none"
_model_status: str = "not_loaded"  # "not_loaded" | "loading" | "loaded" | "cpu_fallback" | "error"
_model_error: str = ""
_model_lock = threading.Lock()

# In-memory background job registry for long-form 2-4 minute song generation
_jobs: Dict[str, Dict[str, Any]] = {}
_jobs_lock = threading.Lock()

# ---------------------------------------------------------------------------
# Arabic Vocal & Musical Style Presets
# ---------------------------------------------------------------------------
PRESETS: Dict[str, Dict[str, Any]] = {
    "صوت غنائي رجالي عاطفي + عود حديث": {
        "id": "emotional_male_oud",
        "arabic_sample_prompt": "أغنية عربية عاطفية بصوت رجالي دافئ وعود شرقي مع إيقاع عصري هادئ ووتريات",
        "english_tags": (
            "emotional male vocal, warm expressive Arabic singing, authentic Oud and modern pop percussion, "
            "lush cinematic strings, atmospheric reverb, studio master"
        ),
        "sample_lyrics": (
            "[Verse 1]\n"
            "في سكون الليل ناديت القمر\n"
            "عن حكايات الهوى وطول السهر\n"
            "[Chorus]\n"
            "يا نغم عمري ويا لحن الحنين\n"
            "في عيونك تبتدي كل السنين"
        ),
        "bpm": 86,
        "root_midi": 50,
        "scale": [0, 1, 4, 5, 7, 8, 10, 12],
        "gm_program": 24,
    },
    "صوت غنائي نسائي نقي + بوب شرقي": {
        "id": "clear_female_pop",
        "arabic_sample_prompt": "أغنية بوب عربي حديث بصوت نسائي نقي وحساس مع بيانو وإيقاع ناعم",
        "english_tags": (
            "clear female vocal, soulful melodic singing, Arabic pop ballad, warm grand piano, "
            "soft electronic beat, crisp studio mix"
        ),
        "sample_lyrics": (
            "[Verse 1]\n"
            "أشرقت شمس الصباح على المدى\n"
            "والأمل في صوتنا صار الصدى\n"
            "[Chorus]\n"
            "غنِّ معي للفرح طول الطريق\n"
            "كل حلمٍ بالوفا يلقى بريق"
        ),
        "bpm": 96,
        "root_midi": 57,
        "scale": [0, 2, 3, 5, 7, 8, 10, 12],
        "gm_program": 0,
    },
    "عود وإيقاع حديث (طرب عصري)": {
        "id": "oud_modern_groove",
        "arabic_sample_prompt": "أغنية طرب عصري بعود شرقي وإيقاع حديث مع غناء متناغم وباص عميق",
        "english_tags": (
            "modern Arabic tarab fusion, expressive vocals, virtuoso Oud riff, modern deep bass, "
            "crisp darbuka and electronic groove, high fidelity"
        ),
        "sample_lyrics": (
            "[Verse 1]\n"
            "على أوتار العود سافرنا سوا\n"
            "نرسم الأنغام في قلب الهوا\n"
            "[Chorus]\n"
            "دقّ الإيقاع وعلّى الصوت\n"
            "أجمل لحظة عمر ما تفوت"
        ),
        "bpm": 104,
        "root_midi": 52,
        "scale": [0, 1, 4, 5, 7, 8, 10, 12],
        "gm_program": 25,
    },
    "هادئ / لو فاي غنائي (Lo-Fi Vocal)": {
        "id": "lofi_chill_vocal",
        "arabic_sample_prompt": "أغنية لو فاي هادئة للدراسة والاسترخاء بصوت ناعم وبيانو كهربائي دافئ",
        "english_tags": (
            "chill lo-fi hip hop song, soft dreamy vocal, warm dusty Rhodes electric piano, "
            "vinyl crackle, mellow boom bap drums, late night study vibe"
        ),
        "sample_lyrics": (
            "[Verse 1]\n"
            "قطرات المطر على زجاج المساء\n"
            "وهدوء يملأ الكون والفضاء\n"
            "[Chorus]\n"
            "نغمٌ بطيء يريح البال\n"
            "في ليالي الصمت والخيال"
        ),
        "bpm": 76,
        "root_midi": 60,
        "scale": [0, 3, 5, 7, 10, 12],
        "gm_program": 4,
    },
    "حماسي / سينمائي أو هيب هوب": {
        "id": "energetic_anthem",
        "arabic_sample_prompt": "أغنية حماسية قوية بصوت جهوري وإيقاع هيب هوب ووتريات ملحمية سريعة",
        "english_tags": (
            "energetic anthem, powerful vocal performance, driving hip-hop drums, "
            "cinematic orchestral strings, deep 808 bass, dramatic build-up"
        ),
        "sample_lyrics": (
            "[Verse 1]\n"
            "خطوة للأمام ما نعرف التراجع\n"
            "كل صعب قدامنا اليوم يتواضع\n"
            "[Chorus]\n"
            "ارفع الراية وكمّل المسير\n"
            "في سماء المجد حلمنا كبير"
        ),
        "bpm": 122,
        "root_midi": 48,
        "scale": [0, 2, 3, 5, 7, 8, 10, 12],
        "gm_program": 81,
    },
}

PRESET_BY_ID = {v["id"]: k for k, v in PRESETS.items()}

ARABIC_TO_ENGLISH_MAP: List[Tuple[str, str]] = [
    ("صوت رجالي", "male vocal"),
    ("رجالي", "male vocal"),
    ("صوت نسائي", "female vocal"),
    ("نسائي", "female vocal"),
    ("عاطفي", "emotional heartfelt singing"),
    ("نقي", "clear crisp singing"),
    ("دافئ", "warm intimate tone"),
    ("جهوري", "powerful anthem vocal"),
    ("غنائي", "melodic lead vocals"),
    ("بوب", "modern pop"),
    ("هيب هوب", "hip-hop beat 808 bass"),
    ("راب", "rhythmic rap vocal flow"),
    ("عود", "authentic Arabic Oud"),
    ("ناي", "breathy Ney flute"),
    ("قانون", "Qanun zither"),
    ("كمان", "expressive violin"),
    ("وتريات", "cinematic strings"),
    ("بيانو", "warm piano"),
    ("جيتار", "acoustic guitar"),
    ("طبلة", "darbuka percussion"),
    ("إيقاع", "modern rhythm drums"),
    ("ايقاع", "modern rhythm drums"),
    ("حزين", "melancholic minor key"),
    ("هادئ", "calm ambient chill"),
    ("حماسي", "energetic uplifting"),
    ("ملحمي", "epic cinematic"),
    ("شرقي", "Middle Eastern Arabic maqam"),
    ("لو فاي", "lo-fi chill beat"),
    ("سينثويف", "80s retro synthwave"),
    ("بطيء", "slow tempo"),
    ("سريع", "fast energetic tempo"),
]


def enhance_arabic_tags(arabic_description: str, preset_name: str) -> Tuple[str, int]:
    preset = PRESETS.get(preset_name, list(PRESETS.values())[0])
    cleaned = (arabic_description or "").strip()

    matched: List[str] = []
    for ar_kw, en_tag in ARABIC_TO_ENGLISH_MAP:
        if ar_kw in cleaned and en_tag not in matched:
            matched.append(en_tag)

    bpm = int(preset["bpm"])
    if "بطي" in cleaned:
        bpm = max(62, bpm - 14)
    elif "سريع" in cleaned or "حماس" in cleaned:
        bpm = min(145, bpm + 14)

    if matched:
        tags = f"{', '.join(matched)}, {preset['english_tags']}, {bpm} BPM"
    elif cleaned and all(ord(c) < 128 for c in cleaned):
        tags = f"{cleaned}, {preset['english_tags']}, {bpm} BPM"
    else:
        tags = f"{preset['english_tags']}, {bpm} BPM"

    return tags, bpm


# ---------------------------------------------------------------------------
# GPU / VRAM Diagnostics & ACE-Step Loader
# ---------------------------------------------------------------------------
def get_vram_info() -> Dict[str, Any]:
    if not torch.cuda.is_available():
        return {"cuda_available": False, "device": "CPU", "vram_total_gb": 0.0, "vram_free_gb": 0.0}
    try:
        props = torch.cuda.get_device_properties(0)
        free_bytes, total_bytes = torch.cuda.mem_get_info(0)
        return {
            "cuda_available": True,
            "device": props.name,
            "vram_total_gb": round(total_bytes / (1024**3), 2),
            "vram_free_gb": round(free_bytes / (1024**3), 2),
        }
    except Exception:
        return {
            "cuda_available": True,
            "device": torch.cuda.get_device_name(0),
            "vram_total_gb": 0.0,
            "vram_free_gb": 0.0,
        }


def free_vram():
    gc.collect()
    if torch.cuda.is_available():
        torch.cuda.empty_cache()


def load_acestep_pipeline() -> Tuple[Any, str]:
    """
    Lazy-loads ACE-Step/ACE-Step-v1-3.5B via either:
      1) official `acestep.pipeline_ace_step.ACEStepPipeline`
      2) Hugging Face `diffusers.ACEStepPipeline`
    Returns (pipeline_or_None, backend_kind).
    """
    global _ace_pipeline, _ace_backend_kind, _model_status, _model_error

    with _model_lock:
        if _ace_pipeline is not None:
            return _ace_pipeline, _ace_backend_kind

        vram = get_vram_info()
        if not vram["cuda_available"]:
            _model_status = "cpu_fallback"
            _model_error = "No CUDA GPU detected; using lightweight CPU vocal-synth & MIDI fallback."
            return None, "none"

        _model_status = "loading"
        _model_error = ""
        low_vram = vram["vram_total_gb"] <= 16.5  # e.g. Colab T4 (15-16 GB)

        # Attempt 1: Official ACE-Step package (`pip install git+https://github.com/ace-step/ACE-Step.git`)
        try:
            from acestep.pipeline_ace_step import ACEStepPipeline  # type: ignore

            dtype_str = "bfloat16" if torch.cuda.is_bf16_supported() else "float16"
            sig = inspect.signature(ACEStepPipeline.__init__)
            kwargs: Dict[str, Any] = {}
            if "dtype" in sig.parameters:
                kwargs["dtype"] = dtype_str
            if "cpu_offload" in sig.parameters:
                kwargs["cpu_offload"] = low_vram
            if "torch_compile" in sig.parameters:
                kwargs["torch_compile"] = False

            pipe = ACEStepPipeline(**kwargs)
            if hasattr(pipe, "load_checkpoint") and getattr(pipe, "ace_step_transformer", None) is None:
                pipe.load_checkpoint()
            _ace_pipeline = pipe
            _ace_backend_kind = "acestep_repo"
            _model_status = "loaded"
            return _ace_pipeline, _ace_backend_kind
        except Exception as repo_err:
            last_err = f"acestep package: {repo_err}"

        # Attempt 2: Hugging Face Diffusers ACEStepPipeline
        try:
            from diffusers import ACEStepPipeline as DiffusersACEStepPipeline  # type: ignore

            torch_dtype = torch.bfloat16 if torch.cuda.is_bf16_supported() else torch.float16
            pipe = DiffusersACEStepPipeline.from_pretrained(MODEL_ID, torch_dtype=torch_dtype)
            if low_vram and hasattr(pipe, "enable_model_cpu_offload"):
                pipe.enable_model_cpu_offload()
            else:
                pipe.to("cuda")
            _ace_pipeline = pipe
            _ace_backend_kind = "diffusers"
            _model_status = "loaded"
            return _ace_pipeline, _ace_backend_kind
        except Exception as diff_err:
            _model_status = "error"
            _model_error = f"{last_err} | diffusers: {diff_err}"
            return None, "none"


# ---------------------------------------------------------------------------
# Long-Form Song Section Planner & Audio Stitching
# ---------------------------------------------------------------------------
def build_song_sections(lyrics: str, total_duration: int) -> List[Dict[str, Any]]:
    """
    Splits lyrics and target duration (e.g. 120s - 240s) into musical sections
    of <= 55 seconds each so ACE-Step runs safely within Colab T4 VRAM and stitches
    into a full multi-section song: Verse 1 -> Chorus -> Verse 2 -> Bridge -> Outro.
    """
    total_duration = max(30, min(260, int(total_duration)))
    crossfade_sec = 2.0

    # Parse existing [Section] blocks if present
    cleaned_lyrics = (lyrics or "").strip()
    section_pattern = re.compile(r"(\[[^\]]+\][^\[]*)", re.DOTALL)
    explicit_blocks = [b.strip() for b in section_pattern.findall(cleaned_lyrics) if b.strip()]

    # Determine number of segments (each <= 54s net + 2s overlap)
    if total_duration <= 60:
        num_sections = 1
    elif total_duration <= 105:
        num_sections = 2
    elif total_duration <= 155:
        num_sections = 3
    elif total_duration <= 205:
        num_sections = 4
    else:
        num_sections = 5

    section_templates = [
        ("verse", "المقطع الأول (Verse 1)", "opening verse, lead singing vocals, melodic storytelling"),
        ("chorus", "الكورس الرئيسي (Chorus)", "catchy soaring chorus, prominent lead vocals and rich harmony"),
        ("verse", "المقطع الثاني (Verse 2)", "second verse, rhythmic groove, expressive lead singing"),
        ("bridge", "الجسر الموسيقي (Bridge)", "emotional bridge, dramatic vocal peak and climax"),
        ("outro", "الخاتمة (Outro)", "grand finale chorus singing into gentle melodic outro fade"),
    ]

    # Distribute lyric lines across sections if user didn't supply enough explicit blocks
    lines = [ln.strip() for ln in cleaned_lyrics.splitlines() if ln.strip() and not ln.strip().startswith("[")]
    if not lines:
        lines = ["لا لا لا يا ليل، نغني للأمل والغد الجميل"]

    raw_duration_per_section = (total_duration + (num_sections - 1) * crossfade_sec) / num_sections

    sections: List[Dict[str, Any]] = []
    for idx in range(num_sections):
        tag_en, tag_ar, mood_cue = section_templates[idx % len(section_templates)]
        if idx < len(explicit_blocks):
            sec_lyrics = explicit_blocks[idx]
        else:
            start_i = (idx * len(lines)) // num_sections
            end_i = max(start_i + 1, ((idx + 1) * len(lines)) // num_sections)
            slice_lines = lines[start_i:end_i] or lines
            sec_lyrics = f"[{tag_en}]\n" + "\n".join(slice_lines)

        sections.append(
            {
                "index": idx + 1,
                "total": num_sections,
                "label_en": tag_en,
                "label_ar": tag_ar,
                "mood_cue": mood_cue,
                "lyrics": sec_lyrics,
                "duration": round(raw_duration_per_section, 1),
            }
        )
    return sections


def stitch_audio_sections(
    section_arrays: List[Tuple[np.ndarray, int]],
    crossfade_sec: float = 2.0,
) -> Tuple[np.ndarray, int]:
    """
    Stitches multiple audio arrays smoothly using equal-power cosine crossfades
    so there are no clicks or abrupt cuts between Verse / Chorus / Bridge / Outro.
    """
    if not section_arrays:
        raise ValueError("No audio sections to stitch.")

    target_sr = section_arrays[0][1]
    normalized_arrays: List[np.ndarray] = []
    for arr, sr in section_arrays:
        a = np.asarray(arr, dtype=np.float32)
        if a.ndim > 1:
            # Ensure shape (samples, channels) -> mix to mono or keep consistent
            if a.shape[0] < a.shape[1]:
                a = a.T
            a = np.mean(a, axis=1)
        if sr != target_sr and len(a) > 1:
            x_old = np.linspace(0, 1, len(a))
            new_len = int(len(a) * target_sr / sr)
            x_new = np.linspace(0, 1, new_len)
            a = np.interp(x_new, x_old, a).astype(np.float32)
        normalized_arrays.append(a)

    if len(normalized_arrays) == 1:
        combined = normalized_arrays[0]
    else:
        fade_samples = int(crossfade_sec * target_sr)
        combined = normalized_arrays[0]
        for nxt in normalized_arrays[1:]:
            overlap = min(fade_samples, len(combined) // 3, len(nxt) // 3)
            if overlap > 10:
                t = np.linspace(0.0, np.pi / 2.0, overlap, dtype=np.float32)
                fade_out = np.cos(t)
                fade_in = np.sin(t)
                blended = combined[-overlap:] * fade_out + nxt[:overlap] * fade_in
                combined = np.concatenate([combined[:-overlap], blended, nxt[overlap:]])
            else:
                combined = np.concatenate([combined, nxt])

    # Gentle 0.1s fade-in and 1.2s outro fade-out
    fi = min(int(0.1 * target_sr), len(combined) // 10)
    fo = min(int(1.2 * target_sr), len(combined) // 6)
    if fi > 0:
        combined[:fi] *= np.linspace(0.0, 1.0, fi, dtype=np.float32)
    if fo > 0:
        combined[-fo:] *= np.linspace(1.0, 0.0, fo, dtype=np.float32)

    peak = float(np.max(np.abs(combined))) or 1.0
    combined = (combined / peak) * 0.92
    return combined, target_sr


def read_wav_as_float(path: str) -> Tuple[np.ndarray, int]:
    if HAS_SOUNDFILE:
        data, sr = sf.read(path, dtype="float32")
        return data, sr
    sr, data = wavfile.read(path)
    if data.dtype == np.int16:
        return (data.astype(np.float32) / 32767.0), sr
    return data.astype(np.float32), sr


def save_wav_and_mp3(audio: np.ndarray, sr: int, wav_path: str, mp3_path: str) -> Optional[str]:
    pcm = np.int16(np.clip(audio, -1.0, 1.0) * 32767)
    wavfile.write(wav_path, sr, pcm)
    if HAS_PYDUB:
        try:
            seg = AudioSegment.from_wav(wav_path)
            seg.export(mp3_path, format="mp3", bitrate="192k")
            return mp3_path
        except Exception:
            return None
    return None


def detect_vocal_language(lyrics: str) -> str:
    """Detect Arabic script vs Latin/English for ACE-Step vocal_language conditioning."""
    if any("\u0600" <= ch <= "\u06FF" for ch in (lyrics or "")):
        return "ar"
    return "en"


# ---------------------------------------------------------------------------
# ACE-Step Single-Section Inference + Safe CPU/MIDI Fallback
# ---------------------------------------------------------------------------
def run_acestep_section(
    pipe: Any,
    backend_kind: str,
    tags: str,
    lyrics: str,
    duration_sec: float,
    section_idx: int,
    seed: int,
    tmp_dir: str,
) -> Tuple[np.ndarray, int]:
    section_wav = os.path.join(tmp_dir, f"sec_{section_idx}.wav")
    vocal_lang = detect_vocal_language(lyrics)
    vocal_reinforced_tags = f"singing, clear lead vocals, {tags}" if "vocal" not in tags.lower() else f"singing, {tags}"

    if backend_kind == "acestep_repo":
        sig = inspect.signature(pipe.__call__)
        call_kwargs: Dict[str, Any] = {}
        if "prompt" in sig.parameters:
            call_kwargs["prompt"] = vocal_reinforced_tags
        if "lyrics" in sig.parameters:
            call_kwargs["lyrics"] = lyrics
        if "vocal_language" in sig.parameters:
            call_kwargs["vocal_language"] = vocal_lang
        if "audio_duration" in sig.parameters:
            call_kwargs["audio_duration"] = float(duration_sec)
        elif "duration" in sig.parameters:
            call_kwargs["duration"] = float(duration_sec)
        if "infer_step" in sig.parameters:
            call_kwargs["infer_step"] = 27
        elif "num_inference_steps" in sig.parameters:
            call_kwargs["num_inference_steps"] = 27
        if "guidance_scale" in sig.parameters:
            call_kwargs["guidance_scale"] = 15.0
        if "guidance_scale_lyric" in sig.parameters:
            call_kwargs["guidance_scale_lyric"] = 1.5
        if "use_erg_tag" in sig.parameters:
            call_kwargs["use_erg_tag"] = True
        if "use_erg_lyric" in sig.parameters:
            call_kwargs["use_erg_lyric"] = True
        if "manual_seeds" in sig.parameters:
            call_kwargs["manual_seeds"] = [seed + section_idx]
        if "save_path" in sig.parameters:
            call_kwargs["save_path"] = section_wav

        out = pipe(**call_kwargs)
        if os.path.exists(section_wav):
            return read_wav_as_float(section_wav)
        if isinstance(out, (list, tuple)) and len(out) > 0 and isinstance(out[0], str) and os.path.exists(out[0]):
            return read_wav_as_float(out[0])
        if isinstance(out, np.ndarray):
            return out.astype(np.float32), 48000
        raise RuntimeError("ACE-Step pipeline returned unexpected output format.")

    # Diffusers ACEStepPipeline
    sig = inspect.signature(pipe.__call__)
    call_kwargs = {"prompt": vocal_reinforced_tags}
    if "lyrics" in sig.parameters:
        call_kwargs["lyrics"] = lyrics
    if "vocal_language" in sig.parameters:
        call_kwargs["vocal_language"] = vocal_lang
    if "duration" in sig.parameters:
        call_kwargs["duration"] = float(duration_sec)
    elif "audio_duration" in sig.parameters:
        call_kwargs["audio_duration"] = float(duration_sec)
    if "num_inference_steps" in sig.parameters:
        call_kwargs["num_inference_steps"] = 27

    out = pipe(**call_kwargs)
    audio_arr = out.audios[0] if hasattr(out, "audios") else out[0]
    if torch.is_tensor(audio_arr):
        audio_arr = audio_arr.detach().cpu().float().numpy()
    sr = getattr(pipe, "sampling_rate", 48000)
    return np.asarray(audio_arr, dtype=np.float32), int(sr)


def generate_fallback_section_and_midi(
    lyrics: str,
    tags: str,
    preset_name: str,
    duration_sec: float,
    bpm: int,
    section_idx: int,
    midi_path: Optional[str] = None,
) -> Tuple[np.ndarray, int]:
    """
    Safe CPU / low-resource fallback synthesizer:
    Produces expressive vocal-formant lead melody + chords + bass + percussion,
    and writes a companion multi-track Standard MIDI (.mid) file.
    """
    preset = PRESETS.get(preset_name, list(PRESETS.values())[0])
    scale = preset["scale"]
    root = preset["root_midi"]
    program = preset["gm_program"]

    seed = int(hashlib.sha256(f"{lyrics}_{tags}_{section_idx}".encode()).hexdigest(), 16) % (2**32)
    rng = np.random.default_rng(seed)

    sr = SAMPLE_RATE_FALLBACK
    n_samples = max(sr, int(duration_sec * sr))
    mix = np.zeros(n_samples, dtype=np.float64)

    midi = MIDIFile(3) if midi_path else None
    if midi:
        for t in range(3):
            midi.addTempo(t, 0, bpm)
        midi.addProgramChange(0, 0, 0, 53)  # Choir/Voice Oohs for vocal lead
        midi.addProgramChange(1, 1, 0, program)
        midi.addProgramChange(2, 2, 0, 33)

    step_sec = 60.0 / bpm / 2.0
    total_steps = int(duration_sec / step_sec)
    degree = section_idx % len(scale)

    for step in range(total_steps):
        t0 = step * step_sec
        if t0 >= duration_sec:
            break
        beat_time = step * 0.5

        if step % 4 == 0:
            c_deg = (step // 4 + section_idx) % len(scale)
            for offset in (0, 2, 4):
                c_note = root + scale[(c_deg + offset) % len(scale)]
                _synth_warm_pad(mix, sr, c_note, t0, min(step_sec * 3.8, duration_sec - t0), 0.11)
                if midi:
                    midi.addNote(1, 1, int(c_note), beat_time, 1.9, 68)
            b_note = root - 12 + scale[c_deg % len(scale)]
            _synth_warm_pad(mix, sr, b_note, t0, min(step_sec * 3.8, duration_sec - t0), 0.22)
            if midi:
                midi.addNote(2, 2, int(b_note), beat_time, 1.9, 90)

        # Vocal-like formant melody
        if step == 0 or rng.random() < 0.76:
            degree = int(np.clip(degree + rng.choice([-2, -1, 0, 1, 2]), 0, len(scale) * 2 - 2))
            lead_midi = root + 12 + (degree // len(scale)) * 12 + scale[degree % len(scale)]
            dur_s = min(step_sec * (1.8 if rng.random() < 0.4 else 0.9), duration_sec - t0)
            _synth_vocal_formant(mix, sr, lead_midi, t0, dur_s, 0.28)
            if midi:
                midi.addNote(0, 0, int(lead_midi), beat_time, max(0.4, dur_s * bpm / 60.0), 102)

    if midi and midi_path:
        with open(midi_path, "wb") as f:
            midi.writeFile(f)

    peak = float(np.max(np.abs(mix))) or 1.0
    return (mix / peak).astype(np.float32), sr


def _synth_warm_pad(buf: np.ndarray, sr: int, midi_note: int, start_s: float, dur_s: float, amp: float):
    if dur_s <= 0.03:
        return
    i0 = max(0, int(start_s * sr))
    cnt = min(len(buf) - i0, int(dur_s * sr))
    if cnt <= 0:
        return
    freq = 440.0 * (2.0 ** ((midi_note - 69) / 12.0))
    t = np.arange(cnt) / sr
    env = np.minimum(1.0, t / 0.04) * np.exp(-t * 1.4)
    buf[i0 : i0 + cnt] += (np.sin(2 * np.pi * freq * t) + 0.35 * np.sin(4 * np.pi * freq * t)) * env * amp


def _synth_vocal_formant(buf: np.ndarray, sr: int, midi_note: int, start_s: float, dur_s: float, amp: float):
    if dur_s <= 0.03:
        return
    i0 = max(0, int(start_s * sr))
    cnt = min(len(buf) - i0, int(dur_s * sr))
    if cnt <= 0:
        return
    freq = 440.0 * (2.0 ** ((midi_note - 69) / 12.0))
    t = np.arange(cnt) / sr
    vibrato = 1.0 + 0.0045 * np.sin(2 * np.pi * 5.4 * t)
    env = np.minimum(1.0, t / 0.03) * np.exp(-t * 1.8)
    f = freq * vibrato
    wave = (
        0.65 * np.sin(2 * np.pi * f * t)
        + 0.30 * np.sin(2 * np.pi * f * 2.0 * t)
        + 0.18 * np.sin(2 * np.pi * f * 3.0 * t)
    )
    buf[i0 : i0 + cnt] += wave * env * amp


# ---------------------------------------------------------------------------
# Full Song Generation Pipeline (Single & Multi-Section Stitching)
# ---------------------------------------------------------------------------
def generate_full_song(
    lyrics: str,
    tags_or_prompt: str,
    preset_name: str,
    duration_seconds: int,
    force_fallback: bool = False,
    progress_callback=None,
) -> Dict[str, Any]:
    english_tags, bpm = enhance_arabic_tags(tags_or_prompt, preset_name)
    sections = build_song_sections(lyrics, duration_seconds)
    total_sections = len(sections)

    timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    track_id = f"alhan_song_{timestamp}_{uuid.uuid4().hex[:5]}"
    wav_path = os.path.join(OUTPUT_DIR, f"{track_id}.wav")
    mp3_path = os.path.join(OUTPUT_DIR, f"{track_id}.mp3")
    midi_path = os.path.join(OUTPUT_DIR, f"{track_id}.mid")

    pipe, backend_kind = (None, "none") if force_fallback else load_acestep_pipeline()
    used_fallback = pipe is None
    engine_label = f"ACE-Step v1-3.5B ({get_vram_info()['device']})" if not used_fallback else "Fallback Vocal Synth + MIDI (Low Resource)"

    seed = int(hashlib.md5(f"{lyrics}_{english_tags}".encode()).hexdigest()[:8], 16)
    section_arrays: List[Tuple[np.ndarray, int]] = []

    with tempfile.TemporaryDirectory() as tmp_dir:
        for idx, sec in enumerate(sections):
            if progress_callback:
                progress_callback(
                    stage="generating_section",
                    stage_arabic=f"جارٍ توليد المقطع {sec['index']} من {total_sections}: {sec['label_ar']}...",
                    current_section=sec["index"],
                    total_sections=total_sections,
                    progress_percent=int(10 + (idx / total_sections) * 70),
                )

            section_prompt = f"{english_tags}, {sec['mood_cue']}"
            if not used_fallback and pipe is not None:
                try:
                    arr, sr = run_acestep_section(
                        pipe=pipe,
                        backend_kind=backend_kind,
                        tags=section_prompt,
                        lyrics=sec["lyrics"],
                        duration_sec=sec["duration"],
                        section_idx=idx,
                        seed=seed,
                        tmp_dir=tmp_dir,
                    )
                    section_arrays.append((arr, sr))
                    free_vram()
                    continue
                except Exception as exc:
                    free_vram()
                    used_fallback = True
                    engine_label = f"Fallback Synth + MIDI (GPU Error: {str(exc)[:45]})"

            arr, sr = generate_fallback_section_and_midi(
                lyrics=sec["lyrics"],
                tags=section_prompt,
                preset_name=preset_name,
                duration_sec=sec["duration"],
                bpm=bpm,
                section_idx=idx,
                midi_path=midi_path if idx == 0 else None,
            )
            section_arrays.append((arr, sr))

    # Ensure MIDI companion exists even when ACE-Step succeeded
    if not os.path.exists(midi_path):
        generate_fallback_section_and_midi(
            lyrics=lyrics,
            tags=english_tags,
            preset_name=preset_name,
            duration_sec=min(60.0, float(duration_seconds)),
            bpm=bpm,
            section_idx=0,
            midi_path=midi_path,
        )

    if progress_callback:
        progress_callback(
            stage="stitching",
            stage_arabic="جارٍ دمج المقاطع الصوتية بانتقالات متناغمة (Crossfade)...",
            current_section=total_sections,
            total_sections=total_sections,
            progress_percent=88,
        )

    stitched_audio, stitched_sr = stitch_audio_sections(section_arrays, crossfade_sec=2.0)

    if progress_callback:
        progress_callback(
            stage="finalizing",
            stage_arabic="جارٍ تجهيز الملف النهائي WAV و MP3...",
            current_section=total_sections,
            total_sections=total_sections,
            progress_percent=95,
        )

    final_mp3 = save_wav_and_mp3(stitched_audio, stitched_sr, wav_path, mp3_path)
    actual_duration = int(round(len(stitched_audio) / float(stitched_sr)))

    return {
        "track_id": track_id,
        "wav_path": wav_path,
        "mp3_path": final_mp3,
        "midi_path": midi_path,
        "english_prompt": english_tags,
        "bpm": bpm,
        "duration_actual": actual_duration,
        "sections_generated": total_sections,
        "engine_label": engine_label,
        "used_fallback": used_fallback,
        "created_at": datetime.now().strftime("%H:%M:%S"),
    }


# ---------------------------------------------------------------------------
# FastAPI REST Endpoints (/health, /generate-song, Async Progress Polling)
# ---------------------------------------------------------------------------
fastapi_app = FastAPI(title="Alhan AI Singing Studio (ACE-Step API)", version="2.0.0")
fastapi_app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


class GenerateSongRequest(BaseModel):
    lyrics: str = ""
    tags: str = ""
    arabic_prompt: str = ""
    english_prompt: Optional[str] = None
    preset: str = "emotional_male_oud"
    duration: int = 120
    force_fallback: bool = False


def _encode_file_b64(path: Optional[str]) -> str:
    if not path or not os.path.exists(path):
        return ""
    with open(path, "rb") as f:
        return base64.b64encode(f.read()).decode("utf-8")


def _build_api_response(res: Dict[str, Any]) -> Dict[str, Any]:
    wav_name = os.path.basename(res["wav_path"])
    mp3_name = os.path.basename(res["mp3_path"]) if res["mp3_path"] else ""
    midi_name = os.path.basename(res["midi_path"]) if res["midi_path"] else ""
    return {
        "track_id": res["track_id"],
        "wav_base64": _encode_file_b64(res["wav_path"]),
        "mp3_base64": _encode_file_b64(res["mp3_path"]),
        "midi_base64": _encode_file_b64(res["midi_path"]),
        "download_wav_url": f"/download/{wav_name}",
        "download_mp3_url": f"/download/{mp3_name}" if mp3_name else "",
        "download_midi_url": f"/download/{midi_name}" if midi_name else "",
        "english_prompt": res["english_prompt"],
        "engine_label": res["engine_label"],
        "bpm": res["bpm"],
        "duration_actual": res["duration_actual"],
        "sections_generated": res["sections_generated"],
    }


@fastapi_app.get("/health")
@fastapi_app.get("/api/health")
def health_check():
    vram = get_vram_info()
    return {
        "status": "ok",
        "engine": MODEL_ID,
        "model_status": _model_status if vram["cuda_available"] else "cpu_fallback",
        "model_error": _model_error,
        "cuda_available": vram["cuda_available"],
        "device": vram["device"],
        "vram_total_gb": vram["vram_total_gb"],
        "vram_free_gb": vram["vram_free_gb"],
        "min_duration_sec": 30,
        "max_duration_sec": 240,
        "recommended_long_form_sec": [120, 150, 180, 240],
    }


@fastapi_app.get("/download/{filename}")
def download_generated_file(filename: str):
    safe_name = os.path.basename(filename)
    file_path = os.path.join(OUTPUT_DIR, safe_name)
    if not os.path.exists(file_path):
        raise HTTPException(status_code=404, detail="Audio file not found.")
    media_type = "audio/wav" if safe_name.endswith(".wav") else "audio/mpeg" if safe_name.endswith(".mp3") else "audio/midi"
    return FileResponse(file_path, media_type=media_type, filename=safe_name)


@fastapi_app.post("/generate-song")
@fastapi_app.post("/api/generate")
def generate_song_sync(req: GenerateSongRequest):
    preset_label = PRESET_BY_ID.get(req.preset, list(PRESETS.keys())[0])
    tags_input = req.tags or req.english_prompt or req.arabic_prompt or PRESETS[preset_label]["arabic_sample_prompt"]
    lyrics_input = req.lyrics.strip() or PRESETS[preset_label]["sample_lyrics"]
    duration = max(30, min(240, int(req.duration)))

    try:
        res = generate_full_song(
            lyrics=lyrics_input,
            tags_or_prompt=tags_input,
            preset_name=preset_label,
            duration_seconds=duration,
            force_fallback=req.force_fallback,
        )
        return _build_api_response(res)
    except Exception as exc:
        raise HTTPException(status_code=500, detail=str(exc))


@fastapi_app.post("/generate-song/start")
def start_song_job(req: GenerateSongRequest):
    job_id = uuid.uuid4().hex[:12]
    preset_label = PRESET_BY_ID.get(req.preset, list(PRESETS.keys())[0])
    tags_input = req.tags or req.english_prompt or req.arabic_prompt or PRESETS[preset_label]["arabic_sample_prompt"]
    lyrics_input = req.lyrics.strip() or PRESETS[preset_label]["sample_lyrics"]
    duration = max(30, min(240, int(req.duration)))
    planned_sections = len(build_song_sections(lyrics_input, duration))

    with _jobs_lock:
        _jobs[job_id] = {
            "job_id": job_id,
            "status": "running",
            "stage": "initializing",
            "stage_arabic": "جارٍ تهيئة محرك ACE-Step وتقسيم مقاطع الأغنية...",
            "current_section": 0,
            "total_sections": planned_sections,
            "progress_percent": 5,
            "error": "",
            "result": None,
        }

    def _worker():
        def _on_progress(stage: str, stage_arabic: str, current_section: int, total_sections: int, progress_percent: int):
            with _jobs_lock:
                if job_id in _jobs:
                    _jobs[job_id].update(
                        {
                            "stage": stage,
                            "stage_arabic": stage_arabic,
                            "current_section": current_section,
                            "total_sections": total_sections,
                            "progress_percent": progress_percent,
                        }
                    )

        try:
            res = generate_full_song(
                lyrics=lyrics_input,
                tags_or_prompt=tags_input,
                preset_name=preset_label,
                duration_seconds=duration,
                force_fallback=req.force_fallback,
                progress_callback=_on_progress,
            )
            payload = _build_api_response(res)
            with _jobs_lock:
                _jobs[job_id].update(
                    {
                        "status": "completed",
                        "stage": "completed",
                        "stage_arabic": "تم توليد الأغنية الكاملة بنجاح!",
                        "progress_percent": 100,
                        "result": payload,
                    }
                )
        except Exception as exc:
            with _jobs_lock:
                _jobs[job_id].update(
                    {
                        "status": "failed",
                        "stage": "failed",
                        "stage_arabic": f"فشل التوليد: {exc}",
                        "error": str(exc),
                    }
                )

    threading.Thread(target=_worker, daemon=True).start()
    return {"job_id": job_id, "status": "running", "total_sections": planned_sections}


@fastapi_app.get("/generate-song/status/{job_id}")
def get_song_job_status(job_id: str):
    with _jobs_lock:
        job = _jobs.get(job_id)
        if not job:
            raise HTTPException(status_code=404, detail="Job ID not found.")
        return {
            "job_id": job["job_id"],
            "status": job["status"],
            "stage": job["stage"],
            "stage_arabic": job["stage_arabic"],
            "current_section": job["current_section"],
            "total_sections": job["total_sections"],
            "progress_percent": job["progress_percent"],
            "error": job["error"],
        }


@fastapi_app.get("/generate-song/result/{job_id}")
def get_song_job_result(job_id: str):
    with _jobs_lock:
        job = _jobs.get(job_id)
        if not job:
            raise HTTPException(status_code=404, detail="Job ID not found.")
        if job["status"] == "failed":
            raise HTTPException(status_code=500, detail=job["error"])
        if job["status"] != "completed" or job["result"] is None:
            raise HTTPException(status_code=202, detail="Song generation is still in progress.")
        return job["result"]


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


def on_preset_changed(preset_name: str):
    preset = PRESETS.get(preset_name, list(PRESETS.values())[0])
    en, _ = enhance_arabic_tags(preset["arabic_sample_prompt"], preset_name)
    return preset["arabic_sample_prompt"], preset["sample_lyrics"], en


def gradio_generate_song(
    lyrics_text: str,
    style_prompt: str,
    preset_name: str,
    duration_sec: int,
    force_fallback: bool,
    history_rows: List[List[str]],
    progress=gr.Progress(),
):
    def _cb(stage: str, stage_arabic: str, current_section: int, total_sections: int, progress_percent: int):
        progress(progress_percent / 100.0, desc=stage_arabic)

    res = generate_full_song(
        lyrics=lyrics_text,
        tags_or_prompt=style_prompt,
        preset_name=preset_name,
        duration_seconds=int(duration_sec),
        force_fallback=force_fallback,
        progress_callback=_cb,
    )
    status_md = (
        f"تم توليد الأغنية بنجاح عبر **{res['engine_label']}** | "
        f"المدة الفعلية: `{res['duration_actual']} ثانية` | عدد المقاطع المدمجة: `{res['sections_generated']}`"
    )
    new_row = [
        res["created_at"],
        preset_name,
        f"{res['duration_actual']} ث",
        str(res["sections_generated"]),
        res["engine_label"],
    ]
    updated_history = [new_row] + (history_rows or [])
    return (
        res["wav_path"],
        res["wav_path"],
        res["mp3_path"],
        res["midi_path"],
        res["english_prompt"],
        status_md,
        updated_history,
    )


def build_gradio_ui() -> gr.Blocks:
    first_preset_name = list(PRESETS.keys())[0]
    first_preset = PRESETS[first_preset_name]

    with gr.Blocks(css=RTL_CSS, title="استوديو ألحان - ACE-Step لتوليد الأغاني الكاملة") as demo:
        history_state = gr.State([])

        gr.Markdown(
            """
            # استوديو ألحان — مولّد الأغاني الكاملة بالصوت واللحن (ACE-Step)
            يعمل مجاناً عبر نموذج **ACE-Step/ACE-Step-v1-3.5B** لتوليد أغاني كاملة مع غناء وكلمات وموسيقى بطول **من دقيقتين (120 ث) حتى 4 دقائق (240 ث)** عبر التوليد المتدرج للمقاطع ودمجها بسلاسة.
            """
        )

        with gr.Row():
            with gr.Column(scale=2):
                preset_dropdown = gr.Dropdown(
                    choices=list(PRESETS.keys()),
                    value=first_preset_name,
                    label="قالب الصوت الغنائي والنمط الموسيقي",
                )
                lyrics_box = gr.Textbox(
                    label="كلمات الأغنية (يدعم [Verse 1], [Chorus], [Bridge], [Outro])",
                    value=first_preset["sample_lyrics"],
                    lines=6,
                )
                style_box = gr.Textbox(
                    label="وصف اللحن ونوع الصوت الغنائي بالعربية",
                    value=first_preset["arabic_sample_prompt"],
                    lines=2,
                )
                english_tags_box = gr.Textbox(
                    label="وسوم ACE-Step المحسّنة (إنجليزي)",
                    value=first_preset["english_tags"],
                    lines=2,
                    elem_classes=["english-box"],
                )
                duration_slider = gr.Slider(
                    minimum=30,
                    maximum=240,
                    step=15,
                    value=120,
                    label="مدة الأغنية (120 ث = دقيقتان | 180 ث = 3 دقائق | 240 ث = 4 دقائق)",
                )
                fallback_chk = gr.Checkbox(
                    label="استخدام وضع التوليد البديل الخفيف (CPU / MIDI Fallback)",
                    value=not torch.cuda.is_available(),
                )
                generate_btn = gr.Button("توليد الأغنية الكاملة الآن", variant="primary")

            with gr.Column(scale=2):
                status_md = gr.Markdown("جاهز لتأليف وغناء الأغاني الكاملة.")
                audio_player = gr.Audio(label="مشغّل الأغنية الكاملة", type="filepath")
                with gr.Row():
                    wav_dl = gr.File(label="تنزيل WAV")
                    mp3_dl = gr.File(label="تنزيل MP3")
                    midi_dl = gr.File(label="تنزيل MIDI")

        gr.Markdown("### سجل الأغاني المولّدة")
        history_df = gr.Dataframe(
            headers=["الوقت", "القالب", "المدة", "المقاطع", "المحرك"],
            datatype=["str", "str", "str", "str", "str"],
            interactive=False,
        )

        preset_dropdown.change(
            fn=on_preset_changed,
            inputs=[preset_dropdown],
            outputs=[style_box, lyrics_box, english_tags_box],
        )
        generate_btn.click(
            fn=gradio_generate_song,
            inputs=[lyrics_box, style_box, preset_dropdown, duration_slider, fallback_chk, history_state],
            outputs=[audio_player, wav_dl, mp3_dl, midi_dl, english_tags_box, status_md, history_df],
        )

    return demo


gradio_demo = build_gradio_ui()
app = gr.mount_gradio_app(fastapi_app, gradio_demo, path="/")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=7860)
    parser.add_argument("--preload", action="store_true", help="Preload ACE-Step model weights on startup")
    args = parser.parse_args()

    if args.preload:
        load_acestep_pipeline()

    uvicorn.run(app, host=args.host, port=args.port, timeout_keep_alive=600)
