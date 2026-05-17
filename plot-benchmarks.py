#!/usr/bin/env python3
"""Generate PNG figures for report.md from benchmarks/results.csv."""
import csv
import os
import sys
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt

ROOT = Path(__file__).resolve().parent
CSV = ROOT / "benchmarks" / "results.csv"
OUT = ROOT / "benchmarks" / "figures"
OUT.mkdir(parents=True, exist_ok=True)


def load():
    rows = []
    with open(CSV) as f:
        for r in csv.DictReader(f):
            rows.append(r)
    return rows


def by_part(rows, part):
    return [r for r in rows if r["part"] == part]


def num(row, key, cast=float):
    return cast(row[key])


def style():
    plt.rcParams.update({
        "figure.figsize": (8, 5),
        "axes.grid": True,
        "grid.alpha": 0.3,
        "axes.titleweight": "bold",
        "font.size": 11,
    })


def plot_part_a(rows):
    A = sorted(by_part(rows, "A"), key=lambda r: int(r["extraMetricValue"]))
    shards = [int(r["extraMetricValue"]) for r in A]
    thr = [num(r, "throughputTxPerSec") for r in A]
    p95 = [num(r, "p95Ms") for r in A]
    avg = [num(r, "avgMs") for r in A]

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(12, 4.5))
    ax1.plot(shards, thr, "o-", color="#1f77b4", linewidth=2, markersize=10)
    ax1.set_xlabel("Participants in tx plan")
    ax1.set_ylabel("Throughput (tx/s)")
    ax1.set_title("Throughput vs participants in plan")
    ax1.set_xticks(shards)
    for x, y in zip(shards, thr):
        ax1.annotate(f"{y:.1f}", (x, y), textcoords="offset points", xytext=(0, 8), ha="center")

    ax2.plot(shards, avg, "o-", label="avg", color="#2ca02c", linewidth=2, markersize=8)
    ax2.plot(shards, p95, "s-", label="p95", color="#d62728", linewidth=2, markersize=8)
    ax2.set_xlabel("Participants in tx plan")
    ax2.set_ylabel("Latency (ms)")
    ax2.set_title("Latency vs participants in plan")
    ax2.set_xticks(shards)
    ax2.legend()

    fig.suptitle("Part A — Scaling by number of participants", fontsize=13)
    fig.tight_layout()
    fig.savefig(OUT / "part-a-scaling.png", dpi=120)
    plt.close(fig)


def plot_part_b(rows):
    B = sorted(by_part(rows, "B"), key=lambda r: int(r["extraMetricValue"]))
    bal = [int(r["extraMetricValue"]) for r in B]
    abort = [num(r, "abortRatio") for r in B]
    commit = [num(r, "commitRatio") for r in B]
    thr = [num(r, "throughputTxPerSec") for r in B]

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(12, 4.5))
    x = list(range(len(bal)))
    width = 0.35
    ax1.bar([i - width / 2 for i in x], commit, width, label="commitRatio", color="#2ca02c")
    ax1.bar([i + width / 2 for i in x], abort, width, label="abortRatio", color="#d62728")
    ax1.set_xticks(x)
    ax1.set_xticklabels([f"{b}\n({b/100:.1f}× amount)" for b in bal])
    ax1.set_xlabel("Sender starting balance")
    ax1.set_ylabel("Ratio")
    ax1.set_ylim(0, 1.05)
    ax1.set_title("Commit/abort ratio vs balance")
    ax1.legend()
    for i, (c, a) in enumerate(zip(commit, abort)):
        ax1.text(i - width / 2, c + 0.02, f"{c:.2f}", ha="center", fontsize=9)
        ax1.text(i + width / 2, a + 0.02, f"{a:.2f}", ha="center", fontsize=9)

    ax2.bar(x, thr, color="#1f77b4")
    ax2.set_xticks(x)
    ax2.set_xticklabels([str(b) for b in bal])
    ax2.set_xlabel("Sender starting balance")
    ax2.set_ylabel("Throughput (tx/s)")
    ax2.set_title("Throughput vs balance (commits/sec)")
    for i, t in enumerate(thr):
        ax2.text(i, t + max(thr) * 0.02, f"{t:.1f}", ha="center", fontsize=9)

    fig.suptitle("Part B — Abort rate vs sender balance (amount=100)", fontsize=13)
    fig.tight_layout()
    fig.savefig(OUT / "part-b-abort-ratio.png", dpi=120)
    plt.close(fig)


def plot_part_c(rows):
    C = sorted(by_part(rows, "C"), key=lambda r: int(r["extraMetricValue"]))
    pool = [int(r["extraMetricValue"]) for r in C]
    thr = [num(r, "throughputTxPerSec") for r in C]
    p95 = [num(r, "p95Ms") for r in C]

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(12, 4.5))
    x = list(range(len(pool)))
    ax1.bar(x, thr, color="#1f77b4")
    ax1.set_xticks(x)
    ax1.set_xticklabels([str(p) for p in pool])
    ax1.set_xlabel("Sender pool size")
    ax1.set_ylabel("Throughput (tx/s)")
    ax1.set_title("Throughput vs pool size")
    for i, t in enumerate(thr):
        ax1.text(i, t + max(thr) * 0.01, f"{t:.1f}", ha="center", fontsize=9)

    ax2.plot(pool, p95, "o-", color="#d62728", linewidth=2, markersize=10)
    ax2.set_xlabel("Sender pool size")
    ax2.set_ylabel("p95 latency (ms)")
    ax2.set_title("p95 latency vs pool size")
    ax2.set_xticks(pool)
    for x_, y_ in zip(pool, p95):
        ax2.annotate(f"{y_:.0f}", (x_, y_), textcoords="offset points", xytext=(0, 8), ha="center")

    fig.suptitle("Part C — Contention on hot account (threads=16)", fontsize=13)
    fig.tight_layout()
    fig.savefig(OUT / "part-c-contention.png", dpi=120)
    plt.close(fig)


def plot_part_d(rows):
    d = next(r for r in rows if r["scenario"] == "local-baseline")
    twopc = next(r for r in rows if r["scenario"] == "scaling-2shards")

    labels = ["local CREDIT\n(no 2PC)", "2PC (2-shard)"]
    thr = [num(d, "throughputTxPerSec"), num(twopc, "throughputTxPerSec")]
    avg = [num(d, "avgMs"), num(twopc, "avgMs")]
    p95 = [num(d, "p95Ms"), num(twopc, "p95Ms")]
    p99 = [num(d, "p99Ms"), num(twopc, "p99Ms")]

    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(12, 4.5))
    colors = ["#2ca02c", "#d62728"]
    ax1.bar(labels, thr, color=colors)
    ax1.set_ylabel("Throughput (tx/s)")
    ax1.set_title("Throughput: 2PC vs local")
    ax1.set_yscale("log")
    for i, t in enumerate(thr):
        ax1.text(i, t * 1.1, f"{t:.0f}", ha="center", fontsize=10)

    x = list(range(2))
    width = 0.25
    ax2.bar([i - width for i in x], avg, width, label="avg", color="#1f77b4")
    ax2.bar(x, p95, width, label="p95", color="#ff7f0e")
    ax2.bar([i + width for i in x], p99, width, label="p99", color="#d62728")
    ax2.set_xticks(x)
    ax2.set_xticklabels(labels)
    ax2.set_ylabel("Latency (ms)")
    ax2.set_title("Latency: 2PC vs local")
    ax2.legend()
    for i, vals in enumerate([avg, p95, p99]):
        off = (i - 1) * width
        for j, v in enumerate(vals):
            ax2.text(j + off, v + max(p99) * 0.02, f"{v:.0f}", ha="center", fontsize=8)

    fig.suptitle("Part D — 2PC overhead vs local operation", fontsize=13)
    fig.tight_layout()
    fig.savefig(OUT / "part-d-2pc-vs-local.png", dpi=120)
    plt.close(fig)


def plot_part_e(rows):
    E = [r for r in rows if r["part"] == "E" and r["extraMetricName"] == "walReplayMs"]
    E = sorted(E, key=lambda r: int(r["totalTx"]))
    n = [int(r["totalTx"]) for r in E]
    ms = [int(r["extraMetricValue"]) for r in E]

    fig, ax = plt.subplots(figsize=(8, 5))
    ax.plot(n, ms, "o-", color="#9467bd", linewidth=2, markersize=12)
    ax.set_xscale("log")
    ax.set_xlabel("WAL entries (log scale)")
    ax.set_ylabel("Replay time (ms)")
    ax.set_title("Part E — WAL replay time vs WAL size")
    ax.set_xticks(n)
    ax.get_xaxis().set_major_formatter(matplotlib.ticker.ScalarFormatter())
    for x_, y_ in zip(n, ms):
        ax.annotate(f"{y_} ms", (x_, y_), textcoords="offset points", xytext=(10, 0), va="center")
    fig.tight_layout()
    fig.savefig(OUT / "part-e-replay.png", dpi=120)
    plt.close(fig)


def main():
    rows = load()
    style()
    plot_part_a(rows)
    plot_part_b(rows)
    plot_part_c(rows)
    plot_part_d(rows)
    plot_part_e(rows)
    print(f"Wrote {len(list(OUT.glob('*.png')))} figures to {OUT}")


if __name__ == "__main__":
    main()
