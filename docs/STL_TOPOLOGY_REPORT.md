# MortiseSpace STL Independent Half-Edge 2-Manifold Audit Report

- **Checked STL meshes**: `48`
- **Watertight 2-manifold PASS**: `48/48`
- **Total audited triangles**: `9780`
- **Verifier**: `scripts/verify_stl_watertight.py` (independent Python half-edge checker: zero open edges, zero non-manifold edges, zero flipped windings, strictly positive signed volume, zero NaN/Inf).

| Mesh Source | Triangles | Open Edges | Non-Manifold | Flipped | Volume (mm³) | Bounds (mm) | Result |
| --- | ---: | ---: | ---: | ---: | ---: | --- | :---: |
| `cross_half_lap_bundle.zip:cross_half_lap_lower_beam.stl` | 44 | 0 | 0 | 0 | 130246.6 | 118.8×36.0×36.0 | **PASS** |
| `cross_half_lap_bundle.zip:cross_half_lap_upper_beam.stl` | 44 | 0 | 0 | 0 | 130246.6 | 36.0×36.0×118.8 | **PASS** |
| `dovetail_bundle.zip:dovetail_socket_board.stl` | 68 | 0 | 0 | 0 | 78013.4 | 47.4×59.4×36.0 | **PASS** |
| `dovetail_bundle.zip:dovetail_tail_board.stl` | 60 | 0 | 0 | 0 | 133987.9 | 82.3×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_010mm/dovetail_socket_board.stl` | 68 | 0 | 0 | 0 | 78281.6 | 47.4×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_010mm/dovetail_tail_board.stl` | 60 | 0 | 0 | 0 | 134230.6 | 82.3×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_015mm/dovetail_socket_board.stl` | 68 | 0 | 0 | 0 | 78147.6 | 47.4×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_015mm/dovetail_tail_board.stl` | 60 | 0 | 0 | 0 | 134109.3 | 82.3×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_020mm/dovetail_socket_board.stl` | 68 | 0 | 0 | 0 | 78013.4 | 47.4×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_020mm/dovetail_tail_board.stl` | 60 | 0 | 0 | 0 | 133987.9 | 82.3×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_025mm/dovetail_socket_board.stl` | 68 | 0 | 0 | 0 | 77878.7 | 47.4×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_025mm/dovetail_tail_board.stl` | 60 | 0 | 0 | 0 | 133866.4 | 82.3×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_030mm/dovetail_socket_board.stl` | 68 | 0 | 0 | 0 | 77743.8 | 47.4×59.4×36.0 | **PASS** |
| `dovetail_fit_gauge_5step.zip:tol_030mm/dovetail_tail_board.stl` | 60 | 0 | 0 | 0 | 133744.8 | 82.3×59.4×36.0 | **PASS** |
| `luban_lock_6_bundle.zip:luban_lock_6_key_x0.stl` | 300 | 0 | 0 | 0 | 59271.8 | 100.5×24.3×24.3 | **PASS** |
| `luban_lock_6_bundle.zip:luban_lock_6_pillar_x1.stl` | 220 | 0 | 0 | 0 | 41025.0 | 100.5×24.3×24.3 | **PASS** |
| `luban_lock_6_bundle.zip:luban_lock_6_pillar_y0.stl` | 252 | 0 | 0 | 0 | 44662.1 | 24.3×100.5×24.3 | **PASS** |
| `luban_lock_6_bundle.zip:luban_lock_6_pillar_y1.stl` | 252 | 0 | 0 | 0 | 44662.1 | 24.3×100.5×24.3 | **PASS** |
| `luban_lock_6_bundle.zip:luban_lock_6_pillar_z0.stl` | 236 | 0 | 0 | 0 | 42799.4 | 24.3×24.3×100.5 | **PASS** |
| `luban_lock_6_bundle.zip:luban_lock_6_pillar_z1.stl` | 236 | 0 | 0 | 0 | 42799.4 | 24.3×24.3×100.5 | **PASS** |
| `song_dougong_bundle.zip:song_dougong_huagong.stl` | 156 | 0 | 0 | 0 | 70668.5 | 20.0×51.2×103.8 | **PASS** |
| `song_dougong_bundle.zip:song_dougong_nidaogong.stl` | 220 | 0 | 0 | 0 | 100664.4 | 147.1×63.3×20.0 | **PASS** |
| `song_dougong_bundle.zip:song_dougong_sandou_l.stl` | 108 | 0 | 0 | 0 | 44630.9 | 21.6×44.3×60.3 | **PASS** |
| `song_dougong_bundle.zip:song_dougong_sandou_r.stl` | 108 | 0 | 0 | 0 | 44630.9 | 21.6×44.3×60.3 | **PASS** |
| `song_dougong_bundle.zip:song_dougong_zuodou.stl` | 332 | 0 | 0 | 0 | 107780.1 | 60.3×41.2×60.3 | **PASS** |
| `straight_tenon_bundle.zip:straight_tenon_post.stl` | 92 | 0 | 0 | 0 | 145398.8 | 36.0×118.8×36.0 | **PASS** |
| `straight_tenon_bundle.zip:straight_tenon_rail.stl` | 68 | 0 | 0 | 0 | 103792.7 | 104.4×36.0×36.0 | **PASS** |
| `wedged_scarf_bundle.zip:wedged_scarf_brass_wedge.stl` | 76 | 0 | 0 | 0 | 4656.2 | 11.3×7.7×53.3 | **PASS** |
| `wedged_scarf_bundle.zip:wedged_scarf_left_beam.stl` | 368 | 0 | 0 | 0 | 74132.0 | 111.1×36.0×35.8 | **PASS** |
| `wedged_scarf_bundle.zip:wedged_scarf_right_beam.stl` | 788 | 0 | 0 | 0 | 122706.8 | 111.1×36.0×35.8 | **PASS** |
| `zongjiao_corner_bundle.zip:zongjiao_corner_leg_y.stl` | 300 | 0 | 0 | 0 | 101430.4 | 35.9×101.6×35.9 | **PASS** |
| `zongjiao_corner_bundle.zip:zongjiao_corner_rail_x.stl` | 300 | 0 | 0 | 0 | 101358.4 | 101.6×35.9×35.9 | **PASS** |
| `zongjiao_corner_bundle.zip:zongjiao_corner_rail_z.stl` | 252 | 0 | 0 | 0 | 96275.0 | 35.9×35.9×89.5 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_010mm/zongjiao_corner_leg_y.stl` | 300 | 0 | 0 | 0 | 101845.0 | 36.0×101.6×36.0 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_010mm/zongjiao_corner_rail_x.stl` | 300 | 0 | 0 | 0 | 101809.0 | 101.6×36.0×36.0 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_010mm/zongjiao_corner_rail_z.stl` | 252 | 0 | 0 | 0 | 96675.3 | 36.0×36.0×89.5 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_015mm/zongjiao_corner_leg_y.stl` | 300 | 0 | 0 | 0 | 101637.6 | 35.9×101.6×35.9 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_015mm/zongjiao_corner_rail_x.stl` | 300 | 0 | 0 | 0 | 101583.6 | 101.6×35.9×35.9 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_015mm/zongjiao_corner_rail_z.stl` | 252 | 0 | 0 | 0 | 96475.0 | 35.9×35.9×89.5 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_020mm/zongjiao_corner_leg_y.stl` | 300 | 0 | 0 | 0 | 101430.4 | 35.9×101.6×35.9 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_020mm/zongjiao_corner_rail_x.stl` | 300 | 0 | 0 | 0 | 101358.4 | 101.6×35.9×35.9 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_020mm/zongjiao_corner_rail_z.stl` | 252 | 0 | 0 | 0 | 96275.0 | 35.9×35.9×89.5 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_025mm/zongjiao_corner_leg_y.stl` | 300 | 0 | 0 | 0 | 101223.5 | 35.9×101.6×35.9 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_025mm/zongjiao_corner_rail_x.stl` | 300 | 0 | 0 | 0 | 101133.5 | 101.6×35.9×35.9 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_025mm/zongjiao_corner_rail_z.stl` | 252 | 0 | 0 | 0 | 96075.1 | 35.9×35.9×89.4 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_030mm/zongjiao_corner_leg_y.stl` | 300 | 0 | 0 | 0 | 101016.8 | 35.8×101.6×35.8 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_030mm/zongjiao_corner_rail_x.stl` | 300 | 0 | 0 | 0 | 100908.8 | 101.6×35.8×35.8 | **PASS** |
| `zongjiao_corner_fit_gauge_5step.zip:tol_030mm/zongjiao_corner_rail_z.stl` | 252 | 0 | 0 | 0 | 95875.5 | 35.8×35.8×89.4 | **PASS** |
