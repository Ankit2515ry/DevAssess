/**
 * Stands for a database that several servers share, such as Redis. Every call takes a moment, and
 * other requests go on in the meantime. Entries disappear when their time is over.
 */
export class Store {
  #entries = new Map();

  /** The value, or null. */
  async get(key) {
    await answerTime();
    return this.#read(key)?.value ?? null;
  }

  /** Writes a value. It disappears after `milliseconds`. */
  async set(key, value, milliseconds) {
    await answerTime();
    this.#entries.set(key, { value, end: Date.now() + milliseconds });
  }

  /**
   * Adds 1 in a single step. No other request can come in between.
   * The first call creates the entry with the value 1, and it disappears after `milliseconds`.
   * Later calls don't make it live longer.
   * Returns the new value and how long the entry still lives: { value, millisecondsLeft }
   */
  async increment(key, milliseconds) {
    await answerTime();
    const entry = this.#read(key) ?? { value: 0, end: Date.now() + milliseconds };
    entry.value += 1;
    this.#entries.set(key, entry);
    return { value: entry.value, millisecondsLeft: entry.end - Date.now() };
  }

  #read(key) {
    const entry = this.#entries.get(key);
    if (entry && entry.end <= Date.now()) {
      this.#entries.delete(key);
      return undefined;
    }
    return entry;
  }
}

function answerTime() {
  return new Promise((resolve) => setTimeout(resolve, 5));
}
