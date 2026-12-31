from pathlib import Path
out=Path(__file__).resolve().parents[1]/'src/Studio/res/drawable'
paths={
 'ic_wifi':'M2,8Q12,0 22,8M5,12Q12,6 19,12M8.5,15.5Q12,12.5 15.5,15.5M12,19L12,19.1',
 'ic_bt':'M5,6L17,17L11,22V2L17,7L5,18',
 'ic_music':'M10,17V5L20,3V15M10,17a3,3 0,1 1,-3,-3H10M20,15a3,3 0,1 1,-3,-3H20',
 'ic_play':'M6,4L19,12L6,20Z','ic_pause':'M8,5V19M16,5V19',
 'ic_prev':'M5,5V19M18,5L7,12L18,19Z','ic_next':'M19,5V19M6,5L17,12L6,19Z',
 'ic_sun':'M17,12a5,5 0,1 1,-10,0a5,5 0,1 1,10,0M12,2v1M12,21v1M2,12h1M21,12h1M5,5l1,1M18,18l1,1M5,19l1,-1M18,6l1,-1',
 'ic_sound':'M2,9H6L12,4V20L6,15H2ZM16,9Q19,12 16,15M19,6Q25,12 19,18',
 'ic_flash':'M6,3H18V8L15,12V21H9V12L6,8ZM6,7H18M12,14v1',
 'ic_rotate':'M4,9A8,8 0,0 1,19,8L21,10M21,5V10H16M3,14L5,16A8,8 0,0 0,20,15M3,19V14H8',
 'ic_air':'M3,13L10,9V4Q12,0 14,4V9L21,13V15L14,13V18L16,20V21L12,20L8,21V20L10,18V13L3,15Z',
 'ic_moon':'M21,14A9,9 0,0 1,10,3A9,9 0,0 0,21,14Z',
 'ic_camera':'M3,7H7L9,4H15L17,7H21V20H3ZM16,13a4,4 0,1 1,-8,0a4,4 0,1 1,8,0',
 'ic_clock':'M21,12a9,9 0,1 1,-18,0a9,9 0,1 1,18,0M12,6V12L16,14',
 'ic_battery':'M2,7H19V17H2ZM22,10V14M6,10V14M10,10V14',
 'ic_theme':'M12,3Q13,11 21,12Q13,13 12,21Q11,13 3,12Q11,11 12,3ZM19,2V6M17,4H21',
 'ic_settings':'M16,12a4,4 0,1 1,-8,0a4,4 0,1 1,8,0M12,2L20,6V17L12,22L4,17V6Z',
 'ic_close':'M6,6L18,18M18,6L6,18',
}
for name,d in paths.items():
 (out/(name+'.xml')).write_text(f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24"><path android:strokeWidth="1.85" android:strokeLineCap="round" android:strokeLineJoin="round" android:strokeColor="#FFFFFF" android:pathData="{d}"/></vector>\n')

# Solid glyphs retain contrast through the moving, tinted backplate.
solid={
 'ic_air':'M11.9,1.8Q13.7,1.8 13.7,5V9.1L21.6,14V16.2L13.7,13.2V18.4L16.2,20.2V22L12,21L7.8,22V20.2L10.3,18.4V13.2L2.4,16.2V14L10.3,9.1V5Q10.3,1.8 11.9,1.8Z',
 'ic_flash':'M5,3Q5,2 6,2H18Q19,2 19,3V5H5ZM5,6.6H19L15.6,11.5V20Q15.6,22 13.7,22H10.3Q8.4,22 8.4,20V11.5ZM10.9,13V16a1.1,1.1 0,1 0,2.2,0V13a1.1,1.1 0,1 0,-2.2,0',
 'ic_battery':'M4,5.5H17Q20,5.5 20,8.5V15.5Q20,18.5 17,18.5H4Q1,18.5 1,15.5V8.5Q1,5.5 4,5.5ZM21,9H22Q23,9 23,10V14Q23,15 22,15H21ZM9.5,8V11H6.5V13H9.5V16H11.5V13H14.5V11H11.5V8Z',
 'ic_camera':'M4,6H7L8.7,3.6H15.3L17,6H20Q22,6 22,8V18Q22,20 20,20H4Q2,20 2,18V8Q2,6 4,6ZM16.7,12.7a4.7,4.7 0,1 1,-9.4,0a4.7,4.7 0,1 1,9.4,0M15,12.7a3,3 0,1 0,-6,0a3,3 0,1 0,6,0',
 'ic_clock':'M22,12a10,10 0,1 1,-20,0a10,10 0,1 1,20,0M11,5V12.6L16,16L17.1,14.4L13,11.5V5Z',
 'ic_moon':'M21.5,14.4C20.3,19.5 15,23 9.5,21.5C4,20 1,14.9 2.5,9.5C3.6,5.7 6.4,3.2 10,2.4C6.5,10 13.5,17.4 21.5,14.4Z',
 'ic_settings':'M10,2Q12,1 14,2L20,5.7Q21.7,6.7 21.7,8.5V15.5Q21.7,17.3 20,18.3L14,22Q12,23 10,22L4,18.3Q2.3,17.3 2.3,15.5V8.5Q2.3,6.7 4,5.7ZM17,12a5,5 0,1 0,-10,0a5,5 0,1 0,10,0M15,12a3,3 0,1 0,-6,0a3,3 0,1 0,6,0',
 'ic_location':'M12,1.6A8.3,8.3 0,0 1,20.3,10Q20.3,14 13.5,21.5Q12,23 10.5,21.5Q3.7,14 3.7,10A8.3,8.3 0,0 1,12,1.6ZM15.5,10a3.5,3.5 0,1 0,-7,0a3.5,3.5 0,1 0,7,0',
}
for name,d in solid.items():
 (out/(name+'.xml')).write_text(f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24"><path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="{d}"/></vector>\n')
(out/'ic_link.xml').write_text('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24"><path android:strokeWidth="2.6" android:strokeLineCap="round" android:strokeColor="#FFFFFF" android:pathData="M10,6H8a6,6 0,1 0,0,12H10M14,18H16a6,6 0,1 0,0,-12H14M8.5,12H15.5"/></vector>\n')
