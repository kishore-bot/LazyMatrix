use std::ops::Range;
use std::sync::Arc;

const MAX_PREPARED_CELLS: i128 = 4_096;

uniffi::setup_scaffolding!();

#[derive(uniffi::Record)]
pub struct SizeOverride {
    pub index: i64,
    pub size: i64,
}

#[derive(uniffi::Record)]
pub struct Span {
    pub index: i64,
    pub start: i64,
    pub size: i64,
}

#[derive(uniffi::Record)]
pub struct GridWindow {
    pub rows: Vec<Span>,
    pub columns: Vec<Span>,
    pub max_x: i64,
    pub max_y: i64,
}

#[derive(uniffi::Record)]
pub struct GridCell {
    pub row: i64,
    pub column: i64,
}

#[derive(uniffi::Record)]
pub struct CellOrigin {
    pub x: i64,
    pub y: i64,
}

#[derive(Debug, uniffi::Error)]
pub enum GeometryError {
    InvalidAxis,
    ViewportTooDense,
}

impl std::fmt::Display for GeometryError {
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        formatter.write_str(match self {
            Self::InvalidAxis => "Invalid dimensions, size override, or grid extent",
            Self::ViewportTooDense => {
                "LazyMatrix cannot display more than 4096 cells in a single pane"
            }
        })
    }
}

impl std::error::Error for GeometryError {}

struct AxisOverride {
    index: i64,
    size: i64,
    adjustment: i128,
}

struct Axis {
    count: i64,
    default_size: i64,
    overrides: Vec<AxisOverride>,
    extent: i64,
}

impl Axis {
    fn new(
        count: i64,
        default_size: i64,
        mut sizes: Vec<SizeOverride>,
    ) -> Result<Self, GeometryError> {
        if count < 0 || default_size <= 0 {
            return Err(GeometryError::InvalidAxis);
        }
        sizes.sort_unstable_by_key(|size| size.index);
        let mut overrides: Vec<AxisOverride> = Vec::with_capacity(sizes.len());
        let mut adjustment = 0_i128;
        for size in sizes {
            if !(0..count).contains(&size.index)
                || size.size <= 0
                || overrides
                    .last()
                    .is_some_and(|previous| previous.index == size.index)
            {
                return Err(GeometryError::InvalidAxis);
            }
            adjustment += i128::from(size.size) - i128::from(default_size);
            overrides.push(AxisOverride {
                index: size.index,
                size: size.size,
                adjustment,
            });
        }
        let extent = i64::try_from(i128::from(count) * i128::from(default_size) + adjustment)
            .map_err(|_| GeometryError::InvalidAxis)?;
        Ok(Self {
            count,
            default_size,
            overrides,
            extent,
        })
    }

    fn start(&self, index: i64) -> i64 {
        let before = self.overrides.partition_point(|entry| entry.index < index);
        self.start_with_prefix(index, before)
    }

    fn start_with_prefix(&self, index: i64, before: usize) -> i64 {
        let adjustment = before
            .checked_sub(1)
            .map_or(0, |i| self.overrides[i].adjustment);
        (i128::from(index) * i128::from(self.default_size) + adjustment) as i64
    }

    fn index_at(&self, pixel: i64) -> Option<i64> {
        if !(0..self.extent).contains(&pixel) {
            return None;
        }
        if self.overrides.is_empty() {
            return Some(pixel / self.default_size);
        }
        // Search only the sparse overrides, then resolve a uniform gap by division.
        let next = self
            .overrides
            .partition_point(|entry| self.override_end(entry) <= pixel);
        if let Some(entry) = self.overrides.get(next)
            && pixel >= self.override_end(entry) - entry.size
        {
            return Some(entry.index);
        }
        let (first, start) = next.checked_sub(1).map_or((0, 0), |previous| {
            let entry = &self.overrides[previous];
            (entry.index + 1, self.override_end(entry))
        });
        Some(first + (pixel - start) / self.default_size)
    }

    fn override_end(&self, entry: &AxisOverride) -> i64 {
        // The axis constructor bounds the full extent, including all override adjustments.
        (i128::from(entry.index + 1) * i128::from(self.default_size) + entry.adjustment) as i64
    }

    fn max_scroll(&self, viewport: i64) -> i64 {
        (self.extent - viewport.max(0)).max(0)
    }

    fn window_range(&self, requested: i64, viewport: i64, padding: i64, slack: i64) -> Range<i64> {
        if viewport <= 0 || self.count == 0 {
            return 0..0;
        }
        let scroll = requested.clamp(0, self.max_scroll(viewport));
        let start = scroll.saturating_sub(padding).max(0);
        let end = scroll
            .saturating_add(viewport)
            .saturating_add(slack)
            .saturating_add(padding)
            .min(self.extent);
        let first = self
            .index_at(start)
            .expect("nonempty viewport begins inside the axis");
        let last = self
            .index_at(end - 1)
            .expect("nonempty viewport ends inside the axis");
        first..last + 1
    }

    fn spans(&self, range: Range<i64>) -> Vec<Span> {
        let mut next_override = self
            .overrides
            .partition_point(|entry| entry.index < range.start);
        let mut position = self.start_with_prefix(range.start, next_override);
        range
            .map(|index| {
                let size = match self.overrides.get(next_override) {
                    Some(entry) if entry.index == index => {
                        next_override += 1;
                        entry.size
                    }
                    _ => self.default_size,
                };
                let span = Span {
                    index,
                    start: position,
                    size,
                };
                position += size;
                span
            })
            .collect()
    }
}

#[derive(uniffi::Object)]
pub struct GridGeometry {
    rows: Axis,
    columns: Axis,
}

#[uniffi::export]
impl GridGeometry {
    #[uniffi::constructor]
    pub fn new(
        row_count: i64,
        column_count: i64,
        row_height: i64,
        column_width: i64,
        row_sizes: Vec<SizeOverride>,
        column_sizes: Vec<SizeOverride>,
    ) -> Result<Arc<Self>, GeometryError> {
        Ok(Arc::new(Self {
            rows: Axis::new(row_count, row_height, row_sizes)?,
            columns: Axis::new(column_count, column_width, column_sizes)?,
        }))
    }

    #[allow(clippy::too_many_arguments)]
    pub fn viewport(
        &self,
        x: i64,
        y: i64,
        width: i64,
        height: i64,
        padding: i64,
        horizontal: bool,
        vertical: bool,
        slack: i64,
    ) -> Result<GridWindow, GeometryError> {
        let max_x = self.columns.max_scroll(width);
        let max_y = self.rows.max_scroll(height);
        if width <= 0 || height <= 0 || self.rows.count == 0 || self.columns.count == 0 {
            return Ok(GridWindow {
                rows: vec![],
                columns: vec![],
                max_x,
                max_y,
            });
        }

        let ranges = |padding| {
            let rows = self.rows.window_range(
                y,
                height,
                if vertical { padding } else { 0 },
                if vertical { slack.max(0) } else { 0 },
            );
            let columns = self.columns.window_range(
                x,
                width,
                if horizontal { padding } else { 0 },
                if horizontal { slack.max(0) } else { 0 },
            );
            (rows, columns)
        };
        let fits = |(rows, columns): &(Range<i64>, Range<i64>)| {
            i128::from(rows.end - rows.start) * i128::from(columns.end - columns.start)
                <= MAX_PREPARED_CELLS
        };
        let mut prepared = ranges(0);
        if !fits(&prepared) {
            return Err(GeometryError::ViewportTooDense);
        }
        let padding = padding.max(0);
        let requested = ranges(padding);
        if fits(&requested) {
            prepared = requested;
        } else {
            // Keep every visible cell and find the largest affordable padding.
            let (mut low, mut high) = (0, padding);
            while high - low > 1 {
                let middle = low + (high - low) / 2;
                let candidate = ranges(middle);
                if fits(&candidate) {
                    prepared = candidate;
                    low = middle;
                } else {
                    high = middle;
                }
            }
        }
        Ok(GridWindow {
            rows: self.rows.spans(prepared.0),
            columns: self.columns.spans(prepared.1),
            max_x,
            max_y,
        })
    }

    pub fn hit_test(&self, x: i64, y: i64) -> Option<GridCell> {
        Some(GridCell {
            row: self.rows.index_at(y)?,
            column: self.columns.index_at(x)?,
        })
    }

    pub fn cell_origin(&self, row: i64, column: i64) -> Option<CellOrigin> {
        if !(0..self.rows.count).contains(&row) || !(0..self.columns.count).contains(&column) {
            return None;
        }
        Some(CellOrigin {
            x: self.columns.start(column),
            y: self.rows.start(row),
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sparse_sizes_define_half_open_cells() {
        let axis = Axis::new(
            10,
            40,
            vec![SizeOverride {
                index: 2,
                size: 100,
            }],
        )
        .unwrap();
        assert_eq!(axis.index_at(79), Some(1));
        assert_eq!(axis.index_at(80), Some(2));
        assert_eq!(axis.index_at(179), Some(2));
        assert_eq!(axis.index_at(180), Some(3));
        assert_eq!(axis.index_at(460), None);
    }

    #[test]
    fn sparse_lookup_matches_every_pixel_across_overrides_and_uniform_gaps() {
        let axis = Axis::new(
            12,
            4,
            vec![
                SizeOverride { index: 0, size: 2 },
                SizeOverride { index: 3, size: 9 },
                SizeOverride { index: 4, size: 1 },
                SizeOverride { index: 9, size: 8 },
            ],
        )
        .unwrap();
        for span in axis.spans(0..axis.count) {
            for pixel in span.start..span.start + span.size {
                assert_eq!(axis.index_at(pixel), Some(span.index), "pixel {pixel}");
            }
        }
        assert_eq!(axis.index_at(axis.extent), None);
    }

    #[test]
    fn viewport_walks_overrides_after_a_nonzero_prefix() {
        let axis = Axis::new(
            8,
            40,
            vec![
                SizeOverride { index: 0, size: 80 },
                SizeOverride {
                    index: 2,
                    size: 100,
                },
                SizeOverride { index: 3, size: 10 },
                SizeOverride { index: 5, size: 20 },
            ],
        )
        .unwrap();
        let spans = axis.spans(axis.window_range(120, 171, 0, 0));
        let positions: Vec<_> = spans
            .iter()
            .map(|span| (span.index, span.start, span.size))
            .collect();
        assert_eq!(
            positions,
            vec![
                (2, 120, 100),
                (3, 220, 10),
                (4, 230, 40),
                (5, 270, 20),
                (6, 290, 40)
            ]
        );
    }

    #[test]
    fn viewport_uses_i64_offsets_and_stops_at_grid_end() {
        let axis = Axis::new(10_000_000, 400, vec![]).unwrap();
        let spans = axis.spans(axis.window_range(i64::MAX, 900, 200, 0));
        assert_eq!(axis.max_scroll(900), 3_999_999_100);
        assert_eq!(spans.last().unwrap().index, 9_999_999);
        assert!(spans.len() < 5);
    }

    #[test]
    fn rejects_invalid_sizes_and_overflow() {
        assert!(Axis::new(i64::MAX, 2, vec![]).is_err());
        assert!(Axis::new(1, 10, vec![SizeOverride { index: 1, size: 10 }]).is_err());
        assert!(Axis::new(1, 10, vec![SizeOverride { index: 0, size: 0 }]).is_err());
    }

    #[test]
    fn empty_axis_produces_no_cells_or_origins() {
        let grid = GridGeometry::new(0, 100, 42, 124, vec![], vec![]).unwrap();
        let window = grid.viewport(0, 0, 500, 500, 160, true, true, 0).unwrap();
        assert!(window.rows.is_empty() && window.columns.is_empty());
        assert!(grid.cell_origin(0, 0).is_none());
        assert!(grid.hit_test(0, 0).is_none());
    }

    #[test]
    fn huge_padding_is_trimmed_before_allocating_spans() {
        let grid = GridGeometry::new(i64::MAX, i64::MAX, 1, 1, vec![], vec![]).unwrap();
        let window = grid
            .viewport(100, 100, 10, 10, i64::MAX, true, true, 0)
            .unwrap();
        assert_eq!(window.rows.len() * window.columns.len(), 4096);
        assert!(window.rows[0].index < 100);
        assert!(window.rows.last().unwrap().index >= 110);
        assert!(matches!(
            grid.viewport(0, 0, 400, 400, 0, true, true, 0),
            Err(GeometryError::ViewportTooDense)
        ));
    }

    #[test]
    fn forward_slack_keeps_prefetch_coverage_between_anchors() {
        let grid = GridGeometry::new(10_000, 10_000, 1, 1, vec![], vec![]).unwrap();
        let window = grid.viewport(400, 0, 10, 2, 160, true, false, 63).unwrap();
        assert_eq!(
            window.columns.last().unwrap().index,
            400 + 63 + 10 + 160 - 1
        );
        assert_eq!(window.rows.len(), 2);
    }
}
