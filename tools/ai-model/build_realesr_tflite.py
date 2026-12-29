"""Builds core-processing/src/main/assets/models/realesr_general_x4v3_fp16.tflite.

Inputs, from https://github.com/xinntao/Real-ESRGAN/releases/tag/v0.2.5.0 (BSD-3-Clause):
  realesr-general-x4v3.pth      sha256 8dc7edb9ac80ccdc30c3a5dca6616509367f05fbc184ad95b731f05bece96292
  realesr-general-wdn-x4v3.pth  sha256 1641f8c4464b9f097c9fdda5589273713f67cf59f3d909e0bd688f0cee269dca

Usage (Python 3 with tensorflow-cpu and numpy):
  python build_realesr_tflite.py realesr-general-x4v3.pth realesr-general-wdn-x4v3.pth out.tflite

The two weight sets are mixed half and half, as Real-ESRGAN's own "denoise strength 0.5" does. The network is
SRVGGNetCompact (64 channels, 32 body convolutions, PReLU, pixel shuffle x4, plus the nearest-neighbour enlarged
input). Input is one 128 x 128 RGB tile, floats 0..1; output the 512 x 512 tile. Weights are stored as float16.
"""
import sys

import numpy as np
import tensorflow as tf

from torch_weights import load

TILE = 128
DENOISE = 0.5


def weights(general, wdn):
    a = load(general)["params"]
    b = load(wdn)["params"]
    return {k: DENOISE * a[k] + (1 - DENOISE) * b[k] for k in a}


def model(sd):
    inp = tf.keras.Input((TILE, TILE, 3), batch_size=1)

    def conv(x, i, perm=None):
        w, bias = sd[f"body.{i}.weight"], sd[f"body.{i}.bias"]
        if perm is not None:
            w, bias = w[perm], bias[perm]
        layer = tf.keras.layers.Conv2D(w.shape[0], 3, padding="same")
        y = layer(x)
        layer.set_weights([w.transpose(2, 3, 1, 0), bias])
        return y

    def prelu(x, i):
        layer = tf.keras.layers.PReLU(shared_axes=[1, 2])
        y = layer(x)
        layer.set_weights([sd[f"body.{i}.weight"].reshape(1, 1, -1)])
        return y

    x = prelu(conv(inp, 0), 1)
    for k in range(32):
        x = prelu(conv(x, 2 + 2 * k), 3 + 2 * k)
    # PyTorch's PixelShuffle reads channels as (c, dy, dx); depth_to_space as (dy, dx, c).
    x = conv(x, 66, perm=[c * 16 + r for r in range(16) for c in range(3)])
    x = tf.keras.layers.Lambda(lambda t: tf.nn.depth_to_space(t, 4))(x)
    up = tf.keras.layers.UpSampling2D(4, interpolation="nearest")(inp)
    return tf.keras.Model(inp, tf.keras.layers.Add()([x, up]))


def main(general, wdn, out):
    converter = tf.lite.TFLiteConverter.from_keras_model(model(weights(general, wdn)))
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    converter.target_spec.supported_types = [tf.float16]
    with open(out, "wb") as f:
        f.write(converter.convert())


if __name__ == "__main__":
    main(*sys.argv[1:4])
