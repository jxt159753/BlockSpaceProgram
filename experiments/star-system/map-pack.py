"""Build an opt-in client resource pack for the #455 scale experiment. Never edits the shared shader."""
import json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[2]
SHADER = Path("assets/blockspaceprogram/shaders/core/planet_sky.fsh")
PACK = ROOT / "runs/client/resourcepacks/bsp-star-scale.zip"
NAMES = {
    "en_us": ("Star", "Cinder", "Rime"),
    "zh_cn": ("恒星", "烁岩", "霜棱"),
    "zh_tw": ("恆星", "爍岩", "霜稜"),
}


def surface_seed(name):
    value = 0x811c9dc5
    for byte in name.encode("ascii"):
        value = ((value ^ byte) * 0x1000193) & 0xffffffff
    return value if value < 2**31 else value - 2**32


def prototype_shader():
    source = (ROOT / "src/main/resources" / SHADER).read_text(encoding="utf-8")
    anchor = "        if (Mode == 3) {\n            color = mix("
    if source.count(anchor) != 1:
        raise ValueError("Planet shader changed; inspect the solar disk branch before rebuilding the prototype")
    branch = """        if (Mode == 1 && NightSideBrightness > 0.0 && SurfaceSeed == STAR_SEED) {
            // The prototype has no stellar body flag. Limit this disk to the map's known test body.
            vec3 fixedNormal = vec3(dot(normal, PrimeMeridian), dot(normal, BodyPole),
                                    dot(normal, cross(PrimeMeridian, BodyPole)));
            float limb = max(0.0, dot(-ray, normal));
            float footprint = rayStep * distance / Radius / max(0.1, limb);
            float granulation = filteredSurfaceNoise(fixedNormal, 11.0, footprint)
                    + 0.48 * filteredSurfaceNoise(fixedNormal, 64.0, footprint)
                    + 0.22 * filteredSurfaceNoise(fixedNormal, 147.0, footprint);
            vec3 edge = vec3(1.0, 0.46, 0.13);
            vec3 core = vec3(1.0, 0.91, 0.68);
            color = mix(edge, core, clamp(pow(limb, 0.65) + 0.30 * granulation, 0.0, 1.0));
        } else if (Mode == 3) {
            color = mix("""
    return source.replace(anchor, branch.replace("STAR_SEED", str(surface_seed("bsp_scale:star"))))


if __name__ == "__main__":
    shader = prototype_shader()
    PACK.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(PACK, "w", compression=ZIP_DEFLATED) as pack:
        pack.writestr("pack.mcmeta", json.dumps({"pack": {"pack_format": 34, "description": "BSP #455 scale test"}}))
        pack.writestr(SHADER.as_posix(), shader)
        for code, names in NAMES.items():
            labels = {f"map.blockspaceprogram.body.{key}": label for key, label in zip(("star", "cinder", "rime"), names)}
            pack.writestr(f"assets/blockspaceprogram/lang/{code}.json", json.dumps(labels, ensure_ascii=False))
    print(PACK)
