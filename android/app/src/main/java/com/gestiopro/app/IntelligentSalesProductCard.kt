package com.gestiopro.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gestiopro.app.data.local.ProductEntity

/**
 * Tarjeta del catálogo POS.
 * Muestra el margen real (incluidos márgenes negativos) y conserva el callback
 * del carrito transaccional existente.
 */
@Composable
internal fun IntelligentSalesProductCard(
    product: ProductEntity,
    formattedPrice: String,
    formattedStock: String,
    formattedMargin: String,
    onAdd: () -> Unit
) {
    val positiveMargin = product.priceCents >= product.costCents
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onAdd),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101B3A)),
        border = BorderStroke(1.dp, Color(0xFF16D9FF).copy(alpha = 0.48f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 7.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            ProductCatalogThumbnail(
                productId = product.id,
                productName = product.name,
                modifier = Modifier.fillMaxWidth().height(104.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Text(
                product.name,
                color = Color(0xFFF4F7FF),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "SKU · ${product.sku.ifBlank { "Sin código" }}",
                color = Color(0xFFAFC7E8),
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                formattedPrice,
                color = Color(0xFFFFA62B),
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Existencia", color = Color(0xFFAFC7E8), fontSize = 10.sp)
                Text(
                    formattedStock,
                    color = Color(0xFF25E69A),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Margen", color = Color(0xFF91B9C0), fontSize = 10.sp)
                Text(
                    formattedMargin,
                    color = if (positiveMargin) Color(0xFF9DE6B6) else Color(0xFFFF7185),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF12345B))
                    .padding(horizontal = 9.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Filled.AddShoppingCart,
                    contentDescription = null,
                    tint = Color(0xFFE8F7FF),
                    modifier = Modifier.padding(end = 5.dp)
                )
                Text(
                    "AGREGAR",
                    color = Color(0xFFE8F7FF),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
