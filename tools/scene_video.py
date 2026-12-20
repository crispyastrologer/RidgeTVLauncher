"""Prepares a scene that moves: a short video (made in Gemini) in place of one time of day's picture.

    tools/.venv/Scripts/python tools/scene_video.py city-day design/scene-lab/set2/video/city-day.mp4

It writes:
  app/src/main/assets/scenes/<key>.mp4                the video as a seamless loop: the last 1.5 seconds
                                                      fade into the first, silent, H.264 at its own size
  design/scene-lab/generated/<key>-from-video.jpg     the loop's first frame at 1920x1080, the still that
                                                      scene_prep.py cuts out and the picker shows
  design/scene-lab/generated/<key>-motion.png         where the video moves (white), so scene_prep.py keeps
                                                      the cut-out off the train, the beacon and the water
Then, if something moves in front of the clock (City's train), tools/scene_train.py traces it, and then
scene_prep.py prepares the scene. The camera must not move: the cut-out comes from the still.
"""
import os
import subprocess
import sys

import imageio_ffmpeg

import numpy as np
from PIL import Image, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'scenes')
GEN = os.path.join(ROOT, 'design', 'scene-lab', 'generated')
FADE = 1.5
FF = imageio_ffmpeg.get_ffmpeg_exe()


def length(path):
    err = subprocess.run([FF, '-i', path], capture_output=True, text=True).stderr
    h, m, s = err.split('Duration: ')[1].split(',')[0].split(':')
    return int(h) * 3600 + int(m) * 60 + float(s)


def main(key, src):
    loop = os.path.join(OUT, key + '.mp4')
    end = length(src)
    # A = from FADE to the end, B = the first FADE seconds; B fades in over A's last FADE seconds, so the
    # loop ends on the frame it starts with.
    graph = (f'[0:v]trim={FADE}:{end},setpts=PTS-STARTPTS[a];[0:v]trim=0:{FADE},setpts=PTS-STARTPTS[b];'
             f'[a][b]xfade=transition=fade:duration={FADE}:offset={end - 2 * FADE:.3f},format=yuv420p[v]')
    subprocess.run([FF, '-v', 'error', '-y', '-i', src, '-filter_complex', graph, '-map', '[v]', '-an',
                    '-c:v', 'libx264', '-profile:v', 'high', '-crf', '20', '-preset', 'slow', '-g', '48',
                    '-movflags', '+faststart', loop], check=True)
    subprocess.run([FF, '-v', 'error', '-y', '-i', loop, '-frames:v', '1', '-vf', 'scale=1920:1080:flags=lanczos',
                    '-q:v', '2', os.path.join(GEN, f'{key}-from-video.jpg')], check=True)
    raw = subprocess.run([FF, '-v', 'error', '-i', loop, '-vf', 'scale=960:540', '-f', 'rawvideo', '-pix_fmt', 'gray', '-'],
                         capture_output=True, check=True).stdout
    frames = np.frombuffer(raw, np.uint8).reshape(-1, 540, 960).astype(np.float32)
    moving = frames.max(0) - frames.min(0) > 14
    m = Image.fromarray((moving * 255).astype(np.uint8)).filter(ImageFilter.MaxFilter(9)).resize((1920, 1080))
    m.save(os.path.join(GEN, f'{key}-motion.png'))
    print(key, f'{os.path.getsize(loop) / 1e6:.1f} MB, {len(frames)} frames, moving {moving.mean():.0%}')


if __name__ == '__main__':
    main(*sys.argv[1:3])
