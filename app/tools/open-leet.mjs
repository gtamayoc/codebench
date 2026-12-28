// Pulsa la tarjeta Leet del lanzador y espera al editor. Uso: node open-leet.mjs <puerto>   (lo llama measure.ps1)
import { connect } from './cdp.mjs';

const page = await connect(Number(process.argv[2]));
await page.click('Leet Mode');
await page.until(`document.querySelector('.cm-content')?.textContent.includes('class Solution')`, 'editor con la sesión');
page.close();
