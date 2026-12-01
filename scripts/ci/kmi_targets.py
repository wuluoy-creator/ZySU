"""Supported build targets shared by the local scripts and GitHub Actions."""

from pathlib import Path


SUPPORTED_KMIS = tuple(
    (Path(__file__).resolve().parents[1] / "supported-kmis.txt").read_text(encoding="utf-8").splitlines()
)


def select_kmis(requested: str) -> list[str]:
    if requested == "all":
        return list(SUPPORTED_KMIS)
    selected = list(dict.fromkeys(item.strip() for item in requested.split(",")))
    if any(kmi not in SUPPORTED_KMIS for kmi in selected):
        raise ValueError(f"Unsupported KMI selection: {requested}")
    return selected
