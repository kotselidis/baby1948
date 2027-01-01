package demo.baby;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** A language model with 260,000 weights that tells stories. Its multiplications and sums are done in one of three ways. */
final class Teller {

    enum Way { FLOATS, WHOLE, BABIES }

    /** Numbers from -127 to 127, and for each row what they have to be multiplied by. */
    record Table(int rows, int across, float[] exact, byte[] whole, float[] scale) {
    }

    static final int CONTEXT = 512;
    final Way way;
    int dim, hidden, layers, heads, pairs, words, head;
    private float[] embedding, before, between, end;
    private final Table[][] tables; // for each layer q, k, v, o, 1, 2, 3
    private Table words2;
    private final Crowd crowd = new Crowd();
    private final Crowd.Work[][] works;
    private Crowd.Work scores;
    private final Crowd.Work[][] asks; // for each layer: keys, values
    private final float[][][] keys, values;
    private final byte[][][] wholeKeys, wholeValues;
    private final float[][][] keyScale, valueScale;
    private final byte[][] pieces;
    long sums, wrong, products, others, chain;

    Teller(Path folder, Way way) throws IOException {
        this.way = way;
        var in = ByteBuffer.wrap(Files.readAllBytes(folder.resolve("stories260K.bin"))).order(ByteOrder.LITTLE_ENDIAN);
        dim = in.getInt(); hidden = in.getInt(); layers = in.getInt(); heads = in.getInt(); pairs = in.getInt(); words = in.getInt(); in.getInt();
        head = dim / heads;
        embedding = floats(in, words * dim);
        before = floats(in, layers * dim);
        int kv = head * pairs;
        int[][] shapes = {{dim, dim}, {kv, dim}, {kv, dim}, {dim, dim}, {hidden, dim}, {dim, hidden}, {hidden, dim}};
        tables = new Table[layers][7];
        for (int t = 0; t < 7; t++) {
            if (t == 4) {
                between = floats(in, layers * dim);
            }
            for (int l = 0; l < layers; l++) {
                tables[l][t] = table(shapes[t][0], shapes[t][1], floats(in, shapes[t][0] * shapes[t][1]));
            }
        }
        end = floats(in, dim);
        words2 = table(words, dim, embedding);
        works = new Crowd.Work[layers][];
        asks = new Crowd.Work[layers][];
        keys = new float[layers][CONTEXT][];
        values = new float[layers][CONTEXT][];
        wholeKeys = new byte[layers][CONTEXT][];
        wholeValues = new byte[layers][CONTEXT][];
        keyScale = new float[layers][CONTEXT][pairs];
        valueScale = new float[layers][CONTEXT][pairs];
        if (way == Way.BABIES) {
            for (int l = 0; l < layers; l++) {
                works[l] = new Crowd.Work[] {crowd.plan(dim + 2 * kv, dim, together(tables[l][0], tables[l][1], tables[l][2]), (r, c) -> c),
                        crowd.plan(dim, dim, tables[l][3].whole, (r, c) -> c), crowd.plan(2 * hidden, dim, together(tables[l][4], tables[l][6]), (r, c) -> c), crowd.plan(dim, hidden, tables[l][5].whole, (r, c) -> c)};
                asks[l] = new Crowd.Work[] {crowd.plan(heads * CONTEXT, head, null, (r, c) -> r / CONTEXT * head + c), crowd.plan(heads * head, CONTEXT, null, (r, c) -> r / head * CONTEXT + c)};
            }
            scores = crowd.plan(words, dim, words2.whole, (r, c) -> c);
            crowd.start();
        }
        var names = ByteBuffer.wrap(Files.readAllBytes(folder.resolve("tok512.bin"))).order(ByteOrder.LITTLE_ENDIAN);
        names.getInt();
        pieces = new byte[words][];
        for (int n = 0; n < words; n++) {
            names.getFloat();
            pieces[n] = new byte[names.getInt()];
            names.get(pieces[n]);
        }
    }

    Crowd crowd() {
        return crowd;
    }

    private static float[] floats(ByteBuffer in, int many) {
        var all = new float[many];
        in.asFloatBuffer().get(all);
        in.position(in.position() + 4 * many);
        return all;
    }

    private static Table table(int rows, int across, float[] exact) {
        var whole = new byte[exact.length];
        var scale = new float[rows];
        for (int r = 0; r < rows; r++) {
            scale[r] = most(exact, r * across, across) / 127;
            for (int c = 0; c < across; c++) {
                whole[r * across + c] = (byte) Math.round(exact[r * across + c] / scale[r]);
            }
        }
        return new Table(rows, across, exact, whole, scale);
    }

    private static byte[] together(Table... all) {
        var out = new ByteArrayOutputStream();
        for (var t : all) {
            out.writeBytes(t.whole);
        }
        return out.toByteArray();
    }

    private static float most(float[] x, int from, int many) {
        float most = 1e-20f;
        for (int n = from; n < from + many; n++) {
            most = Math.max(most, Math.abs(x[n]));
        }
        return most;
    }

    private static int[] whole(float[] x, float scale) {
        var w = new int[x.length];
        for (int n = 0; n < w.length; n++) {
            w[n] = Math.round(x[n] / scale);
        }
        return w;
    }

    /** Multiplies tables that all have the same input. */
    private float[][] times(float[] x, Crowd.Work work, Table... all) {
        var out = new float[all.length][];
        float scale = most(x, 0, x.length) / 32767;
        int[] w = whole(x, scale);
        int[] found = way == Way.BABIES ? crowd.run(work, w) : null;
        int at = 0;
        for (int t = 0; t < all.length; t++) {
            var table = all[t];
            out[t] = new float[table.rows];
            for (int r = 0; r < table.rows; r++) {
                if (way == Way.FLOATS) {
                    float sum = 0;
                    for (int c = 0; c < table.across; c++) {
                        sum += table.exact[r * table.across + c] * x[c];
                    }
                    out[t][r] = sum;
                } else {
                    int sum = 0;
                    for (int c = 0; c < table.across; c++) {
                        sum += table.whole[r * table.across + c] * w[c];
                    }
                    out[t][r] = check(sum, found, at++) * table.scale[r] * scale;
                }
            }
            products += (long) table.rows * table.across;
        }
        chain += work == null ? 0 : work.most();
        return out;
    }

    private int check(int sum, int[] found, int at) {
        sums++;
        if (found != null && found[at] != sum) {
            wrong++;
        }
        return found != null ? found[at] : sum;
    }

    private void calm(float[] x, float[] weights, int from) {
        float ss = 0;
        for (float v : x) {
            ss += v * v;
        }
        ss = (float) (1 / Math.sqrt(ss / x.length + 1e-5f));
        for (int n = 0; n < x.length; n++) {
            x[n] = weights[from + n] * (ss * x[n]);
        }
        others += 3L * x.length;
    }

    private static void soften(float[] x, int from, int many) {
        float top = Float.NEGATIVE_INFINITY, sum = 0;
        for (int n = from; n < from + many; n++) {
            top = Math.max(top, x[n]);
        }
        for (int n = from; n < from + many; n++) {
            x[n] = (float) Math.exp(x[n] - top);
            sum += x[n];
        }
        for (int n = from; n < from + many; n++) {
            x[n] /= sum;
        }
    }

    /** @return how likely each word piece is after this one, before the softmax */
    float[] next(int word, int pos) {
        var x = java.util.Arrays.copyOfRange(embedding, word * dim, word * dim + dim);
        int kv = head * pairs, many = heads / pairs;
        for (int l = 0; l < layers; l++) {
            var t = tables[l];
            var in = x.clone();
            calm(in, before, l * dim);
            var work = works[l];
            var qkv = times(in, work == null ? null : work[0], t[0], t[1], t[2]);
            for (int n = 0; n < dim; n += 2) {
                double turn = pos / Math.pow(10000, n % head / (double) head);
                float c = (float) Math.cos(turn), s = (float) Math.sin(turn);
                for (int which = 0; which < (n < kv ? 2 : 1); which++) {
                    float a = qkv[which][n], b = qkv[which][n + 1];
                    qkv[which][n] = a * c - b * s;
                    qkv[which][n + 1] = a * s + b * c;
                    others += 4;
                }
            }
            remember(l, pos, qkv[1], qkv[2]);
            var seen = attend(l, pos, qkv[0]);
            var out = times(seen, work == null ? null : work[1], t[3])[0];
            add(x, out);
            in = x.clone();
            calm(in, between, l * dim);
            var both = times(in, work == null ? null : work[2], t[4], t[6]);
            for (int n = 0; n < hidden; n++) {
                both[0][n] = (float) (both[0][n] / (1 + Math.exp(-both[0][n]))) * both[1][n];
            }
            others += 2L * hidden;
            add(x, times(both[0], work == null ? null : work[3], t[5])[0]);
        }
        calm(x, end, 0);
        return times(x, scores, words2)[0];
    }

    private static void add(float[] x, float[] more) {
        for (int n = 0; n < x.length; n++) {
            x[n] += more[n];
        }
    }

    /** Keys and values become programs too. */
    private void remember(int l, int pos, float[] k, float[] v) {
        keys[l][pos] = k;
        values[l][pos] = v;
        wholeKeys[l][pos] = new byte[k.length];
        wholeValues[l][pos] = new byte[v.length];
        int many = heads / pairs;
        for (int p = 0; p < pairs; p++) {
            float a = keyScale[l][pos][p] = most(k, p * head, head) / 127, b = valueScale[l][pos][p] = most(v, p * head, head) / 127;
            for (int n = p * head; n < p * head + head; n++) {
                wholeKeys[l][pos][n] = (byte) Math.round(k[n] / a);
                wholeValues[l][pos][n] = (byte) Math.round(v[n] / b);
                for (int h = p * many; h < p * many + many && way == Way.BABIES; h++) {
                    crowd.program(asks[l][0].first()[0] + (h * CONTEXT + pos) * head + n % head, wholeKeys[l][pos][n]);
                    crowd.program(asks[l][1].first()[0] + (h * head + n % head) * CONTEXT + pos, wholeValues[l][pos][n]);
                }
            }
        }
    }

    private float[] attend(int l, int pos, float[] q) {
        int many = heads / pairs, now = pos + 1;
        float root = (float) Math.sqrt(head), scale = most(q, 0, dim) / 32767;
        int[] w = whole(q, scale);
        int[] found = way == Way.BABIES ? crowd.run(asks[l][0], w) : null;
        var look = new float[heads * CONTEXT];
        for (int h = 0; h < heads; h++) {
            int p = h / many;
            for (int t = 0; t < now; t++) {
                float exact = 0;
                int sum = 0;
                for (int n = 0; n < head; n++) {
                    exact += q[h * head + n] * keys[l][t][p * head + n];
                    sum += w[h * head + n] * wholeKeys[l][t][p * head + n];
                }
                look[h * CONTEXT + t] = (way == Way.FLOATS ? exact : check(sum, found, h * CONTEXT + t) * scale * keyScale[l][t][p]) / root;
            }
            soften(look, h * CONTEXT, now);
        }
        products += 2L * heads * head * now;
        var out = new float[dim];
        var heavy = look.clone();
        for (int h = 0; h < heads; h++) {
            for (int t = 0; t < now; t++) {
                heavy[h * CONTEXT + t] *= valueScale[l][t][h / many];
            }
        }
        others += 2L * heads * now;
        scale = most(heavy, 0, heavy.length) / 32767;
        w = whole(heavy, scale);
        found = way == Way.BABIES ? crowd.run(asks[l][1], w) : null;
        for (int h = 0; h < heads; h++) {
            for (int n = 0; n < head; n++) {
                float exact = 0;
                int sum = 0;
                for (int t = 0; t < now; t++) {
                    exact += look[h * CONTEXT + t] * values[l][t][h / many * head + n];
                    sum += w[h * CONTEXT + t] * wholeValues[l][t][h / many * head + n];
                }
                out[h * head + n] = way == Way.FLOATS ? exact : check(sum, found, h * head + n) * scale;
            }
        }
        if (way == Way.BABIES) {
            chain += asks[l][0].most() + asks[l][1].most();
        }
        return out;
    }

    /** Always takes the most likely piece. */
    String tell(int most) {
        var told = new ByteArrayOutputStream();
        int word = 1;
        for (int pos = 0; pos < most; pos++) {
            float[] likely = next(word, pos);
            int best = 0;
            for (int n = 1; n < likely.length; n++) {
                best = likely[n] > likely[best] ? n : best;
            }
            if (best == 1) {
                break;
            }
            byte[] piece = pieces[best];
            String text = new String(piece, StandardCharsets.UTF_8);
            if (text.matches("<0x[0-9A-F]{2}>")) {
                told.write(Integer.parseInt(text.substring(3, 5), 16));
            } else {
                int skip = word == 1 && piece.length > 0 && piece[0] == ' ' ? 1 : 0;
                told.write(piece, skip, piece.length - skip);
            }
            word = best;
        }
        return told.toString(StandardCharsets.UTF_8);
    }
}
