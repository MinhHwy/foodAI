import hashlib
from pathlib import Path

import numpy as np

from . import MODEL_DIR

root = MODEL_DIR / "clip31"
VOCAB = """wrap|Bánh cuộn tortilla|sliced tortilla wraps filled with vegetables and shrimp
goi_cuon|Gỏi cuốn|Vietnamese fresh spring rolls with shrimp
burrito|Burrito|Mexican burritos cut in halves showing filling
taco|Taco|Mexican taco in a crunchy folded corn shell
banh_xeo|Bánh xèo|Vietnamese crispy yellow savory crepe
sandwich|Bánh mì kẹp|a long sandwich with lettuce in a sliced bread roll
banh_mi_khong|Bánh mì không|plain baguette bread without filling
hamburger|Hamburger|a hamburger with a round bun
mi_nuoc|Mì nước|a bowl of noodle soup with noodles and meat
ramen|Mì ramen|a bowl of Japanese ramen noodles
pho|Phở|a bowl of Vietnamese pho noodle soup
canh|Canh|a bowl of vegetable soup
com|Cơm|a bowl of steamed rice
com_tam|Cơm tấm|rice with grilled pork and fried egg
ca|Cá|a cooked fish
sushi|Sushi|Japanese sushi rolls
tom|Tôm|shrimp
ga_ran|Gà rán|fried chicken drumsticks
ga_nuong|Gà nướng|roasted chicken
thit_bo|Thịt bò|grilled beef steak
cha_gio|Chả giò|deep fried spring rolls
pizza|Pizza|pizza
trung|Trứng|a fried egg
omelette|Trứng cuộn|rolled omelette egg
salad|Salad|mixed green salad
khoai_tay_chien|Khoai tây chiên|french fries
hotdog|Hot dog|a hot dog
dumpling|Há cảo|dumplings
banh_bao|Bánh bao|steamed stuffed buns
pasta|Mì Ý|a plate of spaghetti
donut|Bánh donut|doughnut
cake|Bánh kem|cake
kem|Kem|ice cream
drink|Đồ uống|a glass of a beverage
apple|Táo|apple fruit
banana|Chuối|banana fruit
fruit|Trái cây|mixed fruit
dessert|Bánh ngọt|pastry
unknown|Chưa rõ|a non food object or a toy
unknown|Chưa rõ|a logo or text or a symbol
unknown|Chưa rõ|an animal or a cartoon character
unknown|Chưa rõ|kitchen utensils or an empty plate"""
VISION = "583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299"
TEXT = "73baab855d406190da9faa498cfedf65f15cf309f4cc7385b7b032e6d08e5c3a"
TOKENIZER = "f7f3b7af117d467b58374797691a6438d3e6b9e9cef800dfd5dced7f697a90cd"


def download():
    import requests

    revision = "6b7c523703ae26e39be4b03774966f8571c7f523"
    root.mkdir(parents=True, exist_ok=True)
    for name, checksum in (
        ("onnx/vision_model_quantized.onnx", VISION),
        ("onnx/text_model_quantized.onnx", TEXT),
        ("tokenizer.json", TOKENIZER),
    ):
        dest = root / Path(name).name
        if dest.is_file() and hashlib.sha256(dest.read_bytes()).hexdigest() == checksum:
            continue
        url = f"https://huggingface.co/Xenova/clip-vit-base-patch32/resolve/{revision}/{name}"
        response = requests.get(url, timeout=120)
        response.raise_for_status()
        if hashlib.sha256(response.content).hexdigest() != checksum:
            raise ValueError(f"Unexpected SHA-256 for {name}")
        dest.write_bytes(response.content)


def build():
    import onnxruntime as ort
    from tokenizers import Tokenizer

    text = root / "text_model_quantized.onnx"
    tok = root / "tokenizer.json"
    if (
        hashlib.sha256(text.read_bytes()).hexdigest() != TEXT
        or hashlib.sha256(tok.read_bytes()).hexdigest() != TOKENIZER
    ):
        raise ValueError("Unexpected CLIP encoder or tokenizer")
    t = Tokenizer.from_file(str(tok))
    t.enable_padding(pad_id=49407, pad_token="<|endoftext|>")
    opt = ort.SessionOptions()
    opt.intra_op_num_threads = 2
    opt.add_session_config_entry("session.intra_op.allow_spinning", "0")
    enc = ort.InferenceSession(str(text), opt, providers=["CPUExecutionProvider"])
    prompts = [line.split("|")[-1] for line in VOCAB.splitlines()]
    result = []
    for prefix in [
        "a cute cartoon drawing of ",
        "a food sticker of ",
        "an illustration of ",
    ]:
        ids = t.encode_batch([prefix + desc for desc in prompts])
        feats = enc.run(
            None, {"input_ids": np.array([v.ids for v in ids], dtype=np.int64)}
        )[0]
        result.append(feats / np.linalg.norm(feats, axis=1, keepdims=True))
    out = np.mean(result, axis=0)
    out /= np.linalg.norm(out, axis=1, keepdims=True)
    np.save(root / "labels.npy", out)
    print(out.shape, hashlib.sha256((root / "labels.npy").read_bytes()).hexdigest())
    (root / "labels.sha256").write_text(
        hashlib.sha256(VOCAB.encode() + (root / "labels.npy").read_bytes()).hexdigest()
    )


def main():
    import argparse

    parser = argparse.ArgumentParser()
    parser.add_argument("--download", action="store_true")
    if parser.parse_args().download:
        download()
    build()


if __name__ == "__main__":
    main()
