#!/usr/bin/env python3
"""
글숨 성우 가이드(docs/voices.html)용 정적 음성 샘플 생성 스크립트.
- Edge Neural TTS (7명): API 키 없이 즉시 생성
- Azure AI Speech 추가 한국어 (6명): AZURE_SPEECH_KEY 환경변수 설정 시 생성 (기본 리전: koreacentral)
- Google Cloud TTS (11명): GOOGLE_CLOUD_TTS_API_KEY 환경변수 설정 시 생성
"""

import asyncio
import base64
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

import edge_tts

OUT_DIR = Path(__file__).resolve().parent.parent / "docs" / "assets" / "voice-samples"
OUT_DIR.mkdir(parents=True, exist_ok=True)

SAMPLE_KO = "글숨은 긴 논문과 전자책을 자연스러운 목소리로 읽어 주는 앱입니다. 오늘도 눈의 피로를 덜고 편하게 들어 보세요."
# 영어 TTS가 'Geulsum'의 'Ge'를 soft G('줄숨')로 읽는 문제를 막기 위해 합성용 발음 표기 사용
SAMPLE_EN = "Guhl-soom reads long academic papers aloud with natural voices, helping you listen comfortably anywhere."

EDGE_VOICES = [
    ("edge_ko_sunhi.mp3", "ko-KR-SunHiNeural", SAMPLE_KO),
    ("edge_ko_injoon.mp3", "ko-KR-InJoonNeural", SAMPLE_KO),
    ("edge_ko_hyunsu.mp3", "ko-KR-HyunsuMultilingualNeural", SAMPLE_KO),
    ("edge_en_aria.mp3", "en-US-AriaNeural", SAMPLE_EN),
    ("edge_en_andrew.mp3", "en-US-AndrewMultilingualNeural", SAMPLE_EN),
    ("edge_en_jenny.mp3", "en-US-JennyNeural", SAMPLE_EN),
    ("edge_en_guy.mp3", "en-US-GuyNeural", SAMPLE_EN),
]

AZURE_EXTRA_VOICES = [
    ("azure_ko_jimin.mp3", "ko-KR-JiMinNeural", "ko-KR", SAMPLE_KO),
    ("azure_ko_bongjin.mp3", "ko-KR-BongJinNeural", "ko-KR", SAMPLE_KO),
    ("azure_ko_gookmin.mp3", "ko-KR-GookMinNeural", "ko-KR", SAMPLE_KO),
    ("azure_ko_seohyeon.mp3", "ko-KR-SeoHyeonNeural", "ko-KR", SAMPLE_KO),
    ("azure_ko_soonbok.mp3", "ko-KR-SoonBokNeural", "ko-KR", SAMPLE_KO),
    ("azure_ko_yujin.mp3", "ko-KR-YuJinNeural", "ko-KR", SAMPLE_KO),
]

GOOGLE_VOICES = [
    ("google_ko_neural2_a.mp3", "ko-KR-Neural2-A", "ko-KR", SAMPLE_KO),
    ("google_ko_neural2_b.mp3", "ko-KR-Neural2-B", "ko-KR", SAMPLE_KO),
    ("google_ko_neural2_c.mp3", "ko-KR-Neural2-C", "ko-KR", SAMPLE_KO),
    ("google_ko_wavenet_a.mp3", "ko-KR-Wavenet-A", "ko-KR", SAMPLE_KO),
    ("google_ko_wavenet_b.mp3", "ko-KR-Wavenet-B", "ko-KR", SAMPLE_KO),
    ("google_ko_wavenet_c.mp3", "ko-KR-Wavenet-C", "ko-KR", SAMPLE_KO),
    ("google_ko_wavenet_d.mp3", "ko-KR-Wavenet-D", "ko-KR", SAMPLE_KO),
    ("google_en_neural2_f.mp3", "en-US-Neural2-F", "en-US", SAMPLE_EN),
    ("google_en_neural2_d.mp3", "en-US-Neural2-D", "en-US", SAMPLE_EN),
    ("google_en_wavenet_f.mp3", "en-US-Wavenet-F", "en-US", SAMPLE_EN),
    ("google_en_wavenet_d.mp3", "en-US-Wavenet-D", "en-US", SAMPLE_EN),
]


async def generate_edge() -> int:
    count = 0
    for filename, voice, text in EDGE_VOICES:
        out_path = OUT_DIR / filename
        communicate = edge_tts.Communicate(text, voice)
        await communicate.save(str(out_path))
        size_kb = out_path.stat().st_size / 1024
        print(f"[Edge] {filename} ({size_kb:.1f} KB)")
        count += 1
    return count


def generate_azure() -> int:
    api_key = os.environ.get("AZURE_SPEECH_KEY", "").strip()
    region = os.environ.get("AZURE_SPEECH_REGION", "koreacentral").strip() or "koreacentral"
    if not api_key:
        print("[Azure] AZURE_SPEECH_KEY 미설정 -> 추가 6개 샘플 스킵")
        return 0

    url = f"https://{region}.tts.speech.microsoft.com/cognitiveservices/v1"
    count = 0
    for filename, voice, locale, text in AZURE_EXTRA_VOICES:
        ssml = (
            f"<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='{locale}'>"
            f"<voice name='{voice}'><prosody rate='+0%' pitch='+0Hz'>{text}</prosody></voice></speak>"
        ).encode("utf-8")
        req = urllib.request.Request(
            url,
            data=ssml,
            headers={
                "Ocp-Apim-Subscription-Key": api_key,
                "Content-Type": "application/ssml+xml",
                "X-Microsoft-OutputFormat": "audio-24khz-48kbitrate-mono-mp3",
                "User-Agent": "GeulsumSampleGen",
            },
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=25) as resp:
            audio_bytes = resp.read()
        out_path = OUT_DIR / filename
        out_path.write_bytes(audio_bytes)
        print(f"[Azure] {filename} ({len(audio_bytes) / 1024:.1f} KB)")
        count += 1
    return count


def generate_google() -> int:
    api_key = (
        os.environ.get("GOOGLE_CLOUD_TTS_API_KEY", "").strip()
        or os.environ.get("GOOGLE_API_KEY", "").strip()
    )
    if not api_key:
        print("[Google] GOOGLE_CLOUD_TTS_API_KEY 미설정 -> 11개 샘플 스킵")
        return 0

    url = f"https://texttospeech.googleapis.com/v1/text:synthesize?key={urllib.parse.quote(api_key)}"
    count = 0
    for filename, voice, locale, text in GOOGLE_VOICES:
        payload = json.dumps(
            {
                "input": {"text": text},
                "voice": {"languageCode": locale, "name": voice},
                "audioConfig": {
                    "audioEncoding": "MP3",
                    "speakingRate": 1.0,
                    "pitch": 0.0,
                },
            }
        ).encode("utf-8")
        req = urllib.request.Request(
            url,
            data=payload,
            headers={"Content-Type": "application/json; charset=utf-8"},
            method="POST",
        )
        with urllib.request.urlopen(req, timeout=25) as resp:
            data = json.loads(resp.read().decode("utf-8"))
        audio_bytes = base64.b64decode(data["audioContent"])
        out_path = OUT_DIR / filename
        out_path.write_bytes(audio_bytes)
        print(f"[Google] {filename} ({len(audio_bytes) / 1024:.1f} KB)")
        count += 1
    return count


async def main() -> None:
    only = set(sys.argv[1:])
    total = 0
    if not only or "edge" in only:
        total += await generate_edge()
    if not only or "azure" in only:
        total += generate_azure()
    if not only or "google" in only:
        total += generate_google()
    print(f"완료: 총 {total}개 파일 생성 ({OUT_DIR})")


if __name__ == "__main__":
    asyncio.run(main())
