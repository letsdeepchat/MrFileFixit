"""Reads a PyTorch .pth state dict into NumPy arrays without installing PyTorch."""
import collections
import pickle
import zipfile

import numpy as np

_DTYPES = {"FloatStorage": np.float32, "HalfStorage": np.float16}


def load(path):
    archive = zipfile.ZipFile(path)
    root = archive.namelist()[0].split("/")[0]

    class Storage:
        def __init__(self, dtype, key):
            self.dtype, self.key = dtype, key

    def rebuild(storage, offset, size, stride, *_):
        data = np.frombuffer(archive.read(f"{root}/data/{storage.key}"), dtype=storage.dtype)
        count = int(np.prod(size)) if size else 1
        return data[offset:offset + count].reshape(size).copy()

    class Unpickler(pickle.Unpickler):
        def find_class(self, module, name):
            if name == "_rebuild_tensor_v2":
                return rebuild
            if name in _DTYPES:
                return name
            if name == "OrderedDict":
                return collections.OrderedDict
            raise pickle.UnpicklingError(f"unexpected class {module}.{name}")

        def persistent_load(self, pid):
            _, storage_type, key, _, _ = pid
            return Storage(_DTYPES[storage_type], key)

    return Unpickler(archive.open(f"{root}/data.pkl")).load()
