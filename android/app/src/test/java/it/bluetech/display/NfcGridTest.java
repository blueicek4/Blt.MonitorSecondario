package it.bluetech.display;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** La griglia della ricerca: dove si legge il telefono, quanto pesa ogni riquadro, il punto e il raggio. */
public class NfcGridTest {
    private static final int WIDTH = 1920;
    private static final int HEIGHT = 1080;

    /** Il riquadro che si illumina in quella colonna e riga (l'ordine è a serpentina). */
    private static int cellAt(NfcGrid grid, int column, int row) {
        for (int i = 0; i < grid.cells(); i++)
            if (Math.abs(grid.centerX(i) - (column + 0.5f) / grid.columns) < 1e-6 && Math.abs(grid.centerY(i) - (row + 0.5f) / grid.rows) < 1e-6)
                return i;
        throw new AssertionError("riquadro " + column + "," + row + " non c'è");
    }

    private static void hold(NfcGrid grid, int cell, int read, int of) {
        for (int i = 0; i < of; i++)
            grid.sample(cell, i < read);
    }

    @Test
    public void The_cells_go_back_and_forth_so_the_phone_always_moves_to_the_next_one() {
        NfcGrid grid = new NfcGrid(true);
        assertEquals(4, grid.columns);
        assertEquals(3, grid.rows);
        for (int i = 1; i < grid.cells(); i++) {
            float dx = Math.abs(grid.centerX(i) - grid.centerX(i - 1)) * grid.columns;
            float dy = Math.abs(grid.centerY(i) - grid.centerY(i - 1)) * grid.rows;
            assertEquals("dal riquadro " + i + " al successivo", 1f, dx + dy, 1e-4f);
        }
        NfcGrid portrait = new NfcGrid(false);
        assertEquals(3, portrait.columns);
        assertEquals(4, portrait.rows);
    }

    @Test
    public void Never_read_means_no_spot() {
        NfcGrid grid = new NfcGrid(true);
        for (int i = 0; i < grid.cells(); i++)
            hold(grid, i, 0, 20);
        assertNull(grid.result(WIDTH, HEIGHT));
    }

    @Test
    public void Read_on_one_cell_only_the_spot_is_its_center() {
        NfcGrid grid = new NfcGrid(true);
        for (int i = 0; i < grid.cells(); i++)
            hold(grid, i, 0, 20);
        hold(grid, cellAt(grid, 2, 1), 20, 20);
        NfcGrid.Result spot = grid.result(WIDTH, HEIGHT);
        assertEquals(2.5f / 4, spot.x, 1e-4f);
        assertEquals(1.5f / 3, spot.y, 1e-4f);
        assertEquals((HEIGHT / 3f / 2f) / HEIGHT, spot.radius, 1e-4f);   // mezzo riquadro
        assertEquals(1, spot.cells);
        assertFalse(spot.rough);
    }

    @Test
    public void A_cell_at_the_edge_of_the_range_pulls_the_spot_only_a_little() {
        NfcGrid grid = new NfcGrid(true);
        int inside = cellAt(grid, 1, 2);
        int edge = cellAt(grid, 2, 2);
        hold(grid, inside, 20, 20);
        hold(grid, edge, 5, 20);   // al limite del campo: si legge a tratti
        NfcGrid.Result spot = grid.result(WIDTH, HEIGHT);
        float expected = (1.5f / 4 * 1f + 2.5f / 4 * 0.25f) / 1.25f;
        assertEquals(expected, spot.x, 1e-4f);
        assertTrue(spot.x > 1.5f / 4 && spot.x < 2f / 4);   // più vicino al riquadro dove si legge sempre
        assertEquals(2.5f / 3, spot.y, 1e-4f);
        assertEquals(2, spot.cells);
    }

    @Test
    public void Read_almost_everywhere_the_spot_is_only_indicative_and_the_circle_stays_inside_the_screen() {
        NfcGrid grid = new NfcGrid(true);
        for (int i = 0; i < grid.cells(); i++)
            hold(grid, i, 20, 20);
        NfcGrid.Result spot = grid.result(WIDTH, HEIGHT);
        assertEquals(0.5f, spot.x, 1e-4f);
        assertEquals(0.5f, spot.y, 1e-4f);
        assertTrue(spot.rough);
        assertTrue(spot.radius <= 0.5f);
    }
}
